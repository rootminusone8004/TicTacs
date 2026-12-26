"use strict";
// A small QR code encoder: byte mode, error correction L, versions 1 to 5 (up to 106 bytes).
// That is enough for an invite, and avoids downloading a library.

const Qr = (() => {
  const DATA_CODEWORDS = [19, 34, 55, 80, 108];
  const ECC_CODEWORDS = [7, 10, 15, 20, 26];

  // GF(256) for Reed-Solomon.
  const EXP = [];
  const LOG = [];
  for (let i = 0, x = 1; i < 255; i++) {
    EXP[i] = x;
    LOG[x] = i;
    x = x & 128 ? (x << 1) ^ 0x11d : x << 1;
  }
  const multiply = (a, b) => (a && b ? EXP[(LOG[a] + LOG[b]) % 255] : 0);

  function errorCorrection(data, count) {
    let generator = [1];
    for (let i = 0; i < count; i++) {
      const next = Array(generator.length + 1).fill(0);
      generator.forEach((value, j) => {
        next[j] ^= value;
        next[j + 1] ^= multiply(value, EXP[i]);
      });
      generator = next;
    }
    const remainder = [...data, ...Array(count).fill(0)];
    for (let i = 0; i < data.length; i++) {
      const factor = remainder[i];
      generator.forEach((value, j) => { remainder[i + j] ^= multiply(value, factor); });
    }
    return remainder.slice(data.length);
  }

  function codewords(bytes, version) {
    const capacity = DATA_CODEWORDS[version - 1];
    let bits = "0100" + bytes.length.toString(2).padStart(8, "0");
    for (const byte of bytes) bits += byte.toString(2).padStart(8, "0");
    bits += "0000";
    const data = bits.match(/.{8}/g).map((byte) => parseInt(byte, 2));
    for (let pad = 0xec; data.length < capacity; pad ^= 0xec ^ 0x11) data.push(pad);
    return [...data, ...errorCorrection(data, ECC_CODEWORDS[version - 1])];
  }

  const MASKS = [
    (x, y) => (x + y) % 2 === 0,
    (x, y) => y % 2 === 0,
    (x) => x % 3 === 0,
    (x, y) => (x + y) % 3 === 0,
    (x, y) => (Math.floor(y / 2) + Math.floor(x / 3)) % 2 === 0,
    (x, y) => ((x * y) % 2) + ((x * y) % 3) === 0,
    (x, y) => (((x * y) % 2) + ((x * y) % 3)) % 2 === 0,
    (x, y) => (((x + y) % 2) + ((x * y) % 3)) % 2 === 0,
  ];

  /** Rows of booleans, true for dark, or null if text is too long. */
  function encode(text) {
    const bytes = new TextEncoder().encode(text);
    const version = DATA_CODEWORDS.findIndex((capacity) => bytes.length + 2 <= capacity) + 1;
    if (version === 0) return null;
    const bits = codewords(bytes, version).flatMap((word) => [7, 6, 5, 4, 3, 2, 1, 0].map((i) => (word >> i) & 1));
    const candidates = MASKS.map((_, mask) => draw(version, bits, mask));
    return candidates.reduce((best, next) => (penalty(next) < penalty(best) ? next : best));
  }

  function draw(version, bits, mask) {
    const size = 17 + 4 * version;
    const grid = Array.from({ length: size }, () => Array(size).fill(null));
    const set = (x, y, dark) => {
      if (x >= 0 && y >= 0 && x < size && y < size) grid[y][x] = Boolean(dark);
    };
    const square = (cx, cy, radius, isDark) => {
      for (let dy = -radius; dy <= radius; dy++) {
        for (let dx = -radius; dx <= radius; dx++) set(cx + dx, cy + dy, isDark(Math.max(Math.abs(dx), Math.abs(dy))));
      }
    };
    // Timing lines, then the three finder patterns with their light border, then the alignment pattern.
    for (let i = 0; i < size; i++) {
      set(6, i, i % 2 === 0);
      set(i, 6, i % 2 === 0);
    }
    for (const [x, y] of [[3, 3], [size - 4, 3], [3, size - 4]]) square(x, y, 4, (ring) => ring !== 2 && ring !== 4);
    if (version > 1) square(size - 7, size - 7, 2, (ring) => ring !== 1);

    // Format: level L (01) and the mask, with their own error correction, written twice.
    const format = (0b01 << 3) | mask;
    let remainder = format;
    for (let i = 0; i < 10; i++) remainder = (remainder << 1) ^ ((remainder >> 9) * 0x537);
    const formatBits = ((format << 10) | remainder) ^ 0x5412;
    const formatBit = (i) => (formatBits >> i) & 1;
    for (let i = 0; i < 6; i++) set(8, i, formatBit(i));
    set(8, 7, formatBit(6));
    set(8, 8, formatBit(7));
    set(7, 8, formatBit(8));
    for (let i = 9; i < 15; i++) set(14 - i, 8, formatBit(i));
    for (let i = 0; i < 8; i++) set(size - 1 - i, 8, formatBit(i));
    for (let i = 8; i < 15; i++) set(8, size - 15 + i, formatBit(i));
    set(8, size - 8, true);

    // Data zigzags up and down in two-module columns from the right, skipping the timing column.
    let next = 0;
    let isUpward = true;
    for (let right = size - 1; right > 0; right -= 2) {
      if (right === 6) right = 5;
      for (let step = 0; step < size; step++) {
        const y = isUpward ? size - 1 - step : step;
        for (const x of [right, right - 1]) {
          if (grid[y][x] === null) grid[y][x] = Boolean(bits[next++]) !== MASKS[mask](x, y);
        }
      }
      isUpward = !isUpward;
    }
    return grid;
  }

  /** Fewer long runs and solid blocks are easier to scan. */
  function penalty(grid) {
    let total = 0;
    const columns = grid[0].map((_, x) => grid.map((row) => row[x]));
    for (const line of [...grid, ...columns]) {
      for (const run of line.map(Number).join("").match(/0{5,}|1{5,}/g) ?? []) total += run.length - 2;
    }
    for (let y = 1; y < grid.length; y++) {
      for (let x = 1; x < grid.length; x++) {
        const dark = grid[y][x];
        if (grid[y - 1][x] === dark && grid[y][x - 1] === dark && grid[y - 1][x - 1] === dark) total += 3;
      }
    }
    return total;
  }

  return { encode };
})();
