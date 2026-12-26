"use strict";
// Run with: node --test web/
const { test, after } = require("node:test");
const assert = require("node:assert/strict");
const { spawn } = require("node:child_process");
const { readFileSync } = require("node:fs");
const net = require("node:net");
const path = require("node:path");

const source = ["rules.js", "online.js", "qr.js"].map((file) => readFileSync(path.join(__dirname, file), "utf8")).join("\n");
const { Rules, Online, Qr } = new Function(`${source}\nreturn { Rules, Online, Qr };`)();

const matches = [];
let relayProcess;
after(() => {
  matches.forEach((match) => match.leave());
  relayProcess?.kill();
});

test("a square sends the opponent to the matching board", () => {
  const game = Rules.play(Rules.newGame(), 4);
  assert.equal(game.player, "O");
  assert.deepEqual(Rules.legalMoves(game), [36, 37, 38, 39, 40, 41, 42, 43, 44]);
  assert.throws(() => Rules.play(game, 0));
});

test("winning a small board frees whoever is sent there", () => {
  const game = Rules.replay([1, 9, 2, 18, 0]);
  assert.equal(game.boards[0], "X");
  assert.equal(game.forced, -1);
  assert.equal(Rules.isBoardPlayable(game, 0), false);
});

test("the computer finishes legal games, and harder levels win more", () => {
  const playGame = (x, o) => {
    let game = Rules.newGame();
    while (!game.outcome) game = Rules.play(game, Rules.chooseMove(game, game.player === "X" ? x : o));
    return game.outcome;
  };
  const results = Array.from({ length: 20 }, (_, i) =>
    i % 2 ? playGame("medium", "easy") === "X" : playGame("easy", "medium") === "O");
  assert.ok(results.filter(Boolean).length > 12, `medium won ${results.filter(Boolean).length} of 20`);
  assert.ok(playGame("hard", "easy"));
});

test("invites are read like in the app", () => {
  const invite = { key: "K7Q2MX", relay: "wss://name.ngrok-free.app" };
  assert.equal(Online.encodeInvite(invite), "tictacs://join?k=K7Q2MX&r=name.ngrok-free.app");
  assert.deepEqual(Online.findInvite(`Join me!\n\n${Online.encodeInvite(invite)}\nbye`), invite);
  assert.equal(Online.findInvite("tictacs://join?k=K7Q2MX"), null);
  assert.equal(Online.normalizeRelay(" https://Name.ngrok-free.app/ "), "wss://name.ngrok-free.app");
  for (const bad of ["", "two words", "http://x.example", "x.example:99999"]) assert.equal(Online.normalizeRelay(bad), null);
  assert.ok(Online.normalizeKey(Online.generateKey()));
});

test("the room name matches the app's", async () => {
  // The same value is checked in OnlineMessageTest.kt.
  assert.equal((await Online.deriveKeys("K7Q2MX")).room, "6e0d702edcda046db2602c4fade8283d");
});

test("QR codes grow with the text, and too long ones are refused", () => {
  assert.equal(Qr.encode("hi").length, 21);
  assert.equal(Qr.encode("x".repeat(106)).length, 37);
  assert.equal(Qr.encode("x".repeat(107)), null);
});

let relay;
const waitFor = async (condition) => {
  while (!condition()) await new Promise((resolve) => setTimeout(resolve, 5));
};
const start = (options) => {
  const match = new Online.Match({ onChange: () => {}, claimAfterMs: 200, ...options });
  matches.push(match);
  return match;
};
/** Closes the page without leaving the match, and returns what it had saved. */
const kill = (match) => {
  const saved = JSON.parse(JSON.stringify(match.toSaved()));
  match.onChange = () => {};
  match.link.isClosed = true;
  clearInterval(match.clock);
  match.link.socket.close();
  return saved;
};
const resume = (saved) => {
  const match = Online.Match.resume(saved, { onChange: () => {}, claimAfterMs: 200 });
  matches.push(match);
  return match;
};
const connect = async (options = {}) => {
  const game = { key: Online.generateKey(), relay };
  const host = start({ isHost: true, invite: game, ...options });
  await waitFor(() => host.status === "waiting");
  const guest = start({ isHost: false, invite: game, ...options });
  await waitFor(() => guest.hasStarted && host.hasStarted);
  host.play(36);
  await waitFor(() => guest.moves.length === 1);
  return [host, guest];
};

test("two players meet through the real relay", { timeout: 20_000 }, async () => {
  const port = await new Promise((resolve) => {
    const server = net.createServer().listen(0, "127.0.0.1", () => {
      const { port: free } = server.address();
      server.close(() => resolve(free));
    });
  });
  relayProcess = spawn("python3", ["-u", path.join(__dirname, "../relay/tictacs_relay.py"), "--port", String(port)]);
  await new Promise((resolve) => relayProcess.stderr.once("data", resolve));

  relay = `ws://127.0.0.1:${port}`;
  const invite = { key: Online.generateKey(), relay };
  const host = start({ isHost: true, invite });
  await waitFor(() => host.status === "waiting");
  const guest = start({ isHost: false, invite });
  await waitFor(() => guest.hasStarted && host.hasStarted);
  assert.deepEqual([host.side, guest.side], ["X", "O"]);

  while (!host.game.outcome) {
    const mover = host.isMyTurn ? host : guest;
    const count = host.moves.length;
    mover.play(Rules.legalMoves(mover.game)[0]);
    await waitFor(() => host.moves.length === count + 1 && guest.moves.length === count + 1);
  }
  assert.deepEqual(guest.score, host.score);
  guest.playAgain();
  await waitFor(() => guest.round === 2);
  assert.equal(host.moves.length, 0);

  const third = start({ isHost: false, invite });
  await waitFor(() => third.status === "failed");
  assert.equal(third.reason, "GAME_FULL");
  host.leave();
  await waitFor(() => guest.status === "failed");
  assert.equal(guest.reason, "FRIEND_LEFT");
});

test("leaving gives up a game under way", { timeout: 10_000 }, async () => {
  const [host, guest] = await connect();
  guest.leave();
  await waitFor(() => host.game.outcome === "X");
  assert.equal(host.forfeitedBy, "O");
  const [otherHost, otherGuest] = await connect();
  otherHost.leave();
  await waitFor(() => otherGuest.status === "failed");
  assert.deepEqual([otherGuest.game.outcome, otherGuest.score], ["O", [0, 1, 0]]);
});

test("a closed page resumes, or loses if the win was claimed", { timeout: 10_000 }, async () => {
  const [host, guest] = await connect();
  const guestBack = resume(kill(guest));
  await waitFor(() => host.status === "connected" && guestBack.status === "connected");
  guestBack.play(0);
  await waitFor(() => host.moves.length === 2);

  const saved = kill(host);
  await waitFor(() => guestBack.canClaimWin);
  guestBack.claimWin();
  assert.equal(guestBack.game.outcome, "O");
  const hostBack = resume(saved);
  await waitFor(() => hostBack.status === "connected" && guestBack.status === "connected");
  assert.equal(hostBack.forfeitedBy, "X");
  assert.deepEqual(hostBack.score, [0, 1, 0]);
  assert.equal(Online.Match.resume({ ...saved, savedAt: 0 }, {}), null);
});

test("a player who will not move can lose the game", { timeout: 10_000 }, async () => {
  const [host, guest] = await connect({ turnMs: 300, tickMs: 10 });
  assert.equal(host.canClaimWin, false);
  await waitFor(() => host.canClaimWin);
  assert.equal(guest.canClaimWin, false);
  guest.play(0); // Late, but not claimed yet.
  await waitFor(() => host.moves.length === 2);
  assert.equal(host.canClaimWin, false);
  await waitFor(() => guest.canClaimWin);
  guest.claimWin();
  await waitFor(() => guest.forfeitedBy === "X");
  assert.equal(host.forfeitedBy, "X");
  assert.deepEqual([host.score, guest.score], [[0, 1, 0], [0, 1, 0]]);
});

test("reloading the page gives no extra time", { timeout: 10_000 }, async () => {
  const [host, guest] = await connect({ turnMs: 60_000, tickMs: 10 });
  await waitFor(() => host.turnMsLeft < 59_900);
  const before = host.turnMsLeft;
  const back = resume(kill(guest));
  await waitFor(() => host.status === "connected" && back.status === "connected");
  assert.ok(host.turnMsLeft <= before && back.turnMsLeft <= before);
});
