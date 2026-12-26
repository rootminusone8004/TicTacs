"use strict";
// Online play, speaking the same protocol as net/ in the Android app, through relay/tictacs_relay.py.

const Online = (() => {
  const KEY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const KEY_LENGTH = 6;
  const VERSION = 1;
  const ITERATIONS = 20_000;
  const NONCE_BYTES = 12;
  const RETRY_MS = 1000;
  const MAX_RETRY_MS = 8000;
  const ANSWER_TIMEOUT_MS = 15_000;
  const CLAIM_AFTER_MS = 60_000;
  const TURN_MS = 120_000;
  const TICK_MS = 1000;
  const MAX_SAVED_AGE_MS = 24 * 60 * 60 * 1000;

  // ------------------------------------------------------------ invites

  const generateKey = () =>
    [...crypto.getRandomValues(new Uint8Array(KEY_LENGTH))].map((byte) => KEY_ALPHABET[byte % 32]).join("");

  function normalizeKey(text) {
    const key = text.trim().toUpperCase();
    return key.length === KEY_LENGTH && [...key].every((char) => KEY_ALPHABET.includes(char)) ? key : null;
  }

  /** "name.ngrok-free.app" or a pasted https:// address, as a WebSocket URL. Null if it cannot be a relay. */
  function normalizeRelay(text) {
    const host = text.trim().replace(/^(wss|https):\/\//i, "").replace(/\/+$/, "").toLowerCase();
    if (!/^[0-9a-z.-]+(:\d{1,5})?$/.test(host)) return null;
    // Only a relay on this very computer can do without encryption.
    const scheme = /^(localhost|127\.0\.0\.1)(:|$)/.test(host) ? "ws://" : "wss://";
    return URL.canParse(scheme + host) ? scheme + host : null;
  }

  const displayRelay = (url) => url.replace(/^wss?:\/\//, "");

  const encodeInvite = ({ key, relay }) => `tictacs://join?k=${key}&r=${encodeURIComponent(displayRelay(relay))}`;

  /** Finds an invite anywhere in text, so a whole shared message can be pasted. */
  function findInvite(text) {
    const query = /tictacs:\/\/join\?(\S+)/.exec(text)?.[1];
    if (!query) return null;
    const params = new URLSearchParams(query);
    const key = normalizeKey(params.get("k") ?? "");
    const relay = normalizeRelay(params.get("r") ?? "");
    return key && relay ? { key, relay } : null;
  }

  // ------------------------------------------------------------ encryption

  /** The room name the relay sees, and the AES-GCM key it never sees. */
  async function deriveKeys(secretKey) {
    const bytes = (text) => new TextEncoder().encode(text);
    const password = await crypto.subtle.importKey("raw", bytes(secretKey), "PBKDF2", false, ["deriveBits"]);
    const derive = (salt, bits) => crypto.subtle.deriveBits(
      { name: "PBKDF2", hash: "SHA-256", salt: bytes(salt), iterations: ITERATIONS }, password, bits);
    const room = [...new Uint8Array(await derive("tictacs-room-v1", 128))]
      .map((byte) => byte.toString(16).padStart(2, "0")).join("");
    const aes = await crypto.subtle.importKey(
      "raw", await derive("tictacs-enc-v1", 256), "AES-GCM", false, ["encrypt", "decrypt"]);
    return { room, aes };
  }

  async function seal(aes, message) {
    const nonce = crypto.getRandomValues(new Uint8Array(NONCE_BYTES));
    const plain = new TextEncoder().encode(JSON.stringify(message));
    const data = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce }, aes, plain));
    return new Uint8Array([...nonce, ...data]);
  }

  /** Null for anything not written by someone with the secret key. */
  async function unseal(aes, bytes) {
    try {
      const plain = await crypto.subtle.decrypt(
        { name: "AES-GCM", iv: bytes.subarray(0, NONCE_BYTES) }, aes, bytes.subarray(NONCE_BYTES));
      const message = JSON.parse(new TextDecoder().decode(plain));
      return message && typeof message === "object" ? message : null;
    } catch {
      return null;
    }
  }

  // ------------------------------------------------------------ the connection

  const RELAY_ERRORS = { no_room: "NO_GAME", taken: "KEY_TAKEN", full: "RELAY_BUSY", busy: "RELAY_BUSY", version: "RELAY_VERSION" };

  /**
   * The connection to a friend, as host or guest. It reconnects by itself.
   * onStatus gets "connecting", "waiting" (we are online, the friend is not), "connected",
   * "reconnecting" (we are offline) or "failed" with a reason.
   */
  class Link {
    constructor({ isHost, invite, hello, onStatus, onMessage }) {
      Object.assign(this, { isHost, invite, hello, onStatus, onMessage });
      this.friend = null; // Host only: { connection, playerId }
      this.failure = null;
      this.isClosed = false;
      this.outbox = Promise.resolve(); // Encryption is asynchronous; this keeps messages in order.
    }

    async run(isResuming) {
      this.onStatus(isResuming ? "reconnecting" : "connecting");
      this.keys = await deriveKeys(this.invite.key);
      let wasOnline = isResuming;
      let retryMs = RETRY_MS;
      while (!this.isClosed) {
        const end = await this.connectOnce();
        if (this.isClosed) return;
        if (end === "LOST") [wasOnline, retryMs] = [true, RETRY_MS];
        // Once online, even "no game" can pass: the other side may be reconnecting too.
        const reason = this.failure ?? (!wasOnline || end === "RELAY_VERSION" ? end : null);
        if (reason) {
          this.onStatus("failed", reason);
          return;
        }
        // "No game" comes from the relay itself: we are fine, and the host is the one missing.
        this.onStatus(end === "NO_GAME" ? "waiting" : "reconnecting");
        await new Promise((resolve) => setTimeout(resolve, retryMs));
        retryMs = Math.min(retryMs * 2, MAX_RETRY_MS);
      }
    }

    /** Resolves when the connection ends, with "LOST" if the relay had accepted it. */
    connectOnce() {
      return new Promise((resolve) => {
        const socket = new WebSocket(this.invite.relay);
        socket.binaryType = "arraybuffer";
        this.socket = socket;
        let result = "RELAY_UNREACHABLE";
        let isAccepted = false;
        let inbox = Promise.resolve();
        const timeout = setTimeout(() => socket.close(), ANSWER_TIMEOUT_MS);

        const handle = async (data) => {
          if (this.isClosed || this.failure) return;
          if (typeof data !== "string") {
            if (isAccepted) await this.receive(new Uint8Array(data));
            return;
          }
          const control = parse(data);
          if (isAccepted) {
            if (control?.t === "close" && control.id === this.friend?.connection) this.lostFriend();
          } else if (control?.t === "ok") {
            clearTimeout(timeout);
            [isAccepted, result] = [true, "LOST"];
            this.friend = null;
            if (this.isHost) this.onStatus("waiting");
            else this.send({ ...this.hello(), t: "hello", v: VERSION });
          } else {
            result = RELAY_ERRORS[control?.reason] ?? "RELAY_UNREACHABLE";
            socket.close();
          }
        };
        socket.onopen = () => socket.send(
          JSON.stringify({ t: this.isHost ? "host" : "join", room: this.keys.room, v: VERSION }));
        socket.onmessage = ({ data }) => { inbox = inbox.then(() => handle(data)); };
        // An error is always followed by a close.
        socket.onclose = () => {
          clearTimeout(timeout);
          inbox.then(() => resolve(result));
        };
      });
    }

    async receive(bytes) {
      if (!this.isHost) {
        const message = await unseal(this.keys.aes, bytes);
        if (!message) return;
        if (message.t === "refused") this.fail(message.reason);
        else if (message.t === "bye") this.fail("FRIEND_LEFT");
        else {
          this.onStatus("connected");
          this.onMessage(message);
        }
        return;
      }
      const connection = bytes[0];
      const message = await unseal(this.keys.aes, bytes.subarray(1));
      if (message?.t === "hello") this.welcome(connection, message);
      else if (!message || connection !== this.friend?.connection) return;
      else if (message.t === "bye") {
        this.kick(connection);
        this.lostFriend();
        this.onMessage(message);
      } else this.onMessage(message);
    }

    welcome(connection, hello) {
      const isStranger = this.friend && this.friend.playerId !== hello.id;
      if (hello.v !== VERSION || isStranger) {
        this.sendTo(connection, { t: "refused", reason: isStranger ? "GAME_FULL" : "APP_VERSION" });
        this.kick(connection);
        return;
      }
      if (this.friend && this.friend.connection !== connection) this.kick(this.friend.connection);
      this.friend = { connection, playerId: hello.id };
      this.onStatus("connected");
      this.onMessage(hello);
    }

    lostFriend() {
      this.friend = null;
      this.onStatus("waiting");
    }

    fail(reason) {
      this.failure = reason;
      this.socket.close();
    }

    /** Does nothing while disconnected: the next "state" message makes up for it. */
    send(message) {
      if (!this.isHost) this.sendTo(null, message);
      else if (this.friend) this.sendTo(this.friend.connection, message);
    }

    sendTo(connection, message) {
      const socket = this.socket;
      this.enqueue(async () => {
        const sealed = await seal(this.keys.aes, message);
        if (socket.readyState === WebSocket.OPEN) {
          socket.send(connection === null ? sealed : new Uint8Array([connection, ...sealed]));
        }
      });
    }

    kick(connection) {
      const socket = this.socket;
      this.enqueue(() => {
        if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ t: "kick", id: connection }));
      });
    }

    enqueue(task) {
      this.outbox = this.outbox.then(task);
    }

    /** Leaves for good, after telling the friend. */
    leave() {
      this.isClosed = true;
      const socket = this.socket;
      if (!socket) return;
      if (socket.readyState === WebSocket.OPEN) this.send({ t: "bye" });
      this.enqueue(() => socket.close());
    }
  }

  function parse(text) {
    try {
      return JSON.parse(text);
    } catch {
      return null; // Not our relay.
    }
  }

  // ------------------------------------------------------------ the match

  /** The position after moves, won by the other side if somebody gave the game up. */
  function replayMatch(moves, forfeitedBy) {
    const game = Rules.replay(moves);
    return forfeitedBy ? { ...game, outcome: forfeitedBy === "X" ? "O" : "X", forced: -1 } : game;
  }

  const sameRound = (message, match) => message.round === match.round;

  /**
   * One online match. The host's copy of the game is the real one; the guest follows its "state" messages.
   * Leaving gives up a game under way, and a player who stays away or takes too long over a move can have the
   * win claimed against them.
   */
  class Match {
    /** saved is what toSaved() returned, to pick a match up again. */
    constructor({ isHost, invite, hostMovesFirst = true, onChange, onTick = () => {}, saved = null,
      claimAfterMs = CLAIM_AFTER_MS, turnMs = TURN_MS, tickMs = TICK_MS }) {
      Object.assign(this, { isHost, invite, onChange, onTick, claimAfterMs, turnMs, tickMs });
      this.playerId = crypto.randomUUID();
      this.side = isHost === hostMovesFirst ? "X" : "O";
      this.status = "connecting";
      this.reason = null;
      this.hasStarted = false;
      this.round = 1;
      this.moves = [];
      this.score = [0, 0, 0]; // X wins, O wins, draws
      this.forfeitedBy = null;
      this.canClaimWin = false;
      this.turnMsLeft = turnMs; // Only a move starts it again, so reconnecting gains no time.
      Object.assign(this, saved);
      this.game = replayMatch(this.moves, this.forfeitedBy);
      this.link = new Link({
        isHost,
        invite,
        hello: () => ({ id: this.playerId, claim: this.forfeitedBy === this.otherSide ? this.round : undefined }),
        onStatus: (status, reason) => this.onStatus(status, reason),
        onMessage: (message) => (isHost ? this.onGuestMessage(message) : this.onHostMessage(message)),
      });
      // Our own clock kept running while the page was closed.
      if (saved && this.game.player === this.side) this.spend(Date.now() - saved.savedAt);
      this.lastTick = Date.now();
      this.clock = setInterval(() => this.tick(), tickMs);
      this.link.run(saved !== null && (isHost || this.hasStarted));
    }

    /** What to keep so that closing the page does not end the match, or null if it is over for good. */
    toSaved() {
      if (this.status === "failed") return null;
      const { isHost, invite, playerId, side, hasStarted, round, moves, score, forfeitedBy, turnMsLeft } = this;
      return { savedAt: Date.now(), isHost, invite, playerId, side, hasStarted, round, moves, score, forfeitedBy, turnMsLeft };
    }

    /** Null if saved is missing, damaged or too old. */
    static resume(saved, options) {
      if (!saved || !(Date.now() - saved.savedAt < MAX_SAVED_AGE_MS)) return null;
      try {
        return new Match({ ...options, isHost: saved.isHost, invite: saved.invite, saved });
      } catch {
        return null;
      }
    }

    get otherSide() {
      return this.side === "X" ? "O" : "X";
    }

    /** Leaving only costs a game that is really under way. */
    get isAtStake() {
      return this.hasStarted && this.moves.length > 0 && !this.game.outcome;
    }

    onStatus(status, reason = null) {
      if (status === this.status && reason === this.reason) return;
      clearTimeout(this.claimTimer);
      Object.assign(this, { status, reason, canClaimWin: false });
      if (reason === "FRIEND_LEFT") this.friendForfeits();
      if (status === "waiting") {
        this.claimTimer = setTimeout(() => {
          this.canClaimWin = this.isAtStake;
          this.onChange();
        }, this.claimAfterMs);
      }
      this.onChange();
    }

    spend(ms) {
      this.turnMsLeft = Math.max(0, this.turnMsLeft - Math.max(0, ms));
    }

    tick() {
      const now = Date.now();
      const elapsed = now - this.lastTick;
      this.lastTick = now;
      if (!this.isAtStake) return;
      const isTheirTurn = this.game.player !== this.side;
      const areWeOnline = this.status === "connected" || this.status === "waiting";
      if (isTheirTurn) {
        // After a pause their move may be waiting to arrive, so only count time we were really watching.
        if (areWeOnline) this.spend(Math.min(elapsed, 2 * this.tickMs));
      } else if (this.status === "connected" || this.status === "reconnecting") {
        this.spend(elapsed);
      }
      if (isTheirTurn && areWeOnline && this.turnMsLeft === 0 && !this.canClaimWin) {
        this.canClaimWin = true;
        this.onChange();
      }
      this.onTick();
    }

    claimWin() {
      if (!this.canClaimWin) return;
      // A host that is there decides: its move may already be on the way.
      if (!this.isHost && this.status === "connected") {
        this.link.send({ t: "claim", round: this.round, n: this.moves.length });
      } else this.friendForfeits();
    }

    friendForfeits() {
      if (!this.isAtStake) return;
      this.forfeit(this.otherSide);
      if (this.isHost) this.sendState();
      this.onChange();
    }

    /** Ends the game: loser gave it up. */
    forfeit(loser) {
      this.forfeitedBy = loser;
      this.canClaimWin = false;
      this.game = replayMatch(this.moves, loser);
      this.countResult();
    }

    countResult() {
      const result = ["X", "O", "draw"].indexOf(this.game.outcome);
      if (result >= 0) this.score = this.score.with(result, this.score[result] + 1);
    }

    get isMyTurn() {
      return this.status === "connected" && !this.game.outcome && this.game.player === this.side;
    }

    play(index) {
      if (!this.isMyTurn || !Rules.isLegal(this.game, index)) return;
      if (!this.isHost) this.link.send({ t: "play", round: this.round, n: this.moves.length, i: index });
      this.apply(index);
    }

    playAgain() {
      if (this.status !== "connected" || !this.game.outcome) return;
      if (this.isHost) this.nextRound();
      else this.link.send({ t: "again", round: this.round });
    }

    leave() {
      clearTimeout(this.claimTimer);
      clearInterval(this.clock);
      this.onChange = () => {};
      this.link.leave();
    }

    apply(index) {
      this.game = Rules.play(this.game, index);
      this.moves = [...this.moves, index];
      this.countResult();
      this.turnMsLeft = this.turnMs;
      this.canClaimWin = false;
      if (this.isHost) this.sendState();
      this.onChange();
    }

    nextRound() {
      this.round++;
      this.moves = [];
      this.game = Rules.newGame();
      this.forfeitedBy = null;
      this.turnMsLeft = this.turnMs;
      this.sendState();
      this.onChange();
    }

    sendState() {
      this.link.send({
        t: "state", round: this.round, hostX: this.side === "X", moves: this.moves, score: this.score,
        turnLeft: this.turnMsLeft, forfeit: this.forfeitedBy ?? undefined,
      });
    }

    onGuestMessage(message) {
      if (message.t === "hello") {
        // We were away, and the guest claimed the game meanwhile.
        if (message.claim === this.round && this.isAtStake) this.forfeit(this.side);
        this.hasStarted = true;
        this.sendState();
        this.onChange();
      } else if (message.t === "play") {
        const isTheirTurn = !this.game.outcome && this.game.player !== this.side;
        const isCurrent = sameRound(message, this) && message.n === this.moves.length;
        if (isCurrent && isTheirTurn && Rules.isLegal(this.game, message.i)) this.apply(message.i);
        else this.sendState(); // Out of step: show the guest the real game.
      } else if (message.t === "claim") {
        const isCurrent = sameRound(message, this) && message.n === this.moves.length;
        if (isCurrent && this.isAtStake && this.game.player === this.side) this.forfeit(this.side);
        this.sendState();
        this.onChange();
      } else if (message.t === "again" && sameRound(message, this) && this.game.outcome) {
        this.nextRound();
      } else if (message.t === "bye") {
        this.friendForfeits();
      }
    }

    onHostMessage(message) {
      if (message.t !== "state" || !Array.isArray(message.moves) || !Array.isArray(message.score)) return;
      const forfeitedBy = ["X", "O"].includes(message.forfeit) ? message.forfeit : null;
      let game;
      try {
        game = replayMatch(message.moves, forfeitedBy);
      } catch {
        return; // Not a possible game, so not from a working host.
      }
      const side = message.hostX ? "O" : "X";
      const isSameTurn = sameRound(message, this) && message.moves.join() === this.moves.join();
      // The host times our turns, and we time the host's.
      if (game.player === side) this.turnMsLeft = Number(message.turnLeft) || 0;
      else if (!isSameTurn) this.turnMsLeft = this.turnMs;
      Object.assign(this, {
        game,
        side,
        canClaimWin: false,
        forfeitedBy,
        hasStarted: true,
        round: message.round,
        moves: message.moves,
        score: message.score,
      });
      this.onChange();
    }
  }

  return { Match, generateKey, normalizeKey, normalizeRelay, displayRelay, encodeInvite, findInvite, deriveKeys };
})();
