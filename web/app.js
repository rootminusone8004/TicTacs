"use strict";
// The page: which screen shows, and what is on it.

const $ = (id) => document.getElementById(id);
const chosen = (name) => document.querySelector(`input[name="${name}"]:checked`).value;

const FAILURES = {
  RELAY_UNREACHABLE: "Could not reach the relay. Check its address and that it is running.",
  RELAY_BUSY: "The relay is full. Try again later.",
  RELAY_VERSION: "The relay does not match this version of TicTacs.",
  NO_GAME: "No game found for this key. Keep the game open on the phone, then try again.",
  KEY_TAKEN: "This key is already in use. Create a new game.",
  GAME_FULL: "Someone else is already playing this game.",
  APP_VERSION: "Update TicTacs: the two versions do not match.",
  FRIEND_LEFT: "The other player left the game.",
};
const COMPUTER_PAUSE_MS = 450;
const RELAY_STORAGE_KEY = "tictacs.relay";
const MATCH_STORAGE_KEY = "tictacs.match";

/** A game on this computer, with the same shape as Online.Match where the page needs it. */
class LocalMatch {
  constructor({ level, side, onChange }) {
    this.level = level; // null when two people share the keyboard
    this.side = side;
    this.onChange = onChange;
    this.score = [0, 0, 0];
    this.restart();
  }

  get isComputerTurn() {
    return this.level !== null && !this.game.outcome && this.game.player !== this.side;
  }

  get isMyTurn() {
    return !this.game.outcome && !this.isComputerTurn;
  }

  /** Against the computer an undo takes back its reply too. */
  get canUndo() {
    return this.isMyTurn && this.moves.length >= (this.level ? 2 : 1);
  }

  restart() {
    this.moves = [];
    this.game = Rules.newGame();
    this.next();
  }

  play(index) {
    if (!this.isMyTurn || !Rules.isLegal(this.game, index)) return;
    this.apply(index);
  }

  undo() {
    if (!this.canUndo) return;
    this.moves = this.moves.slice(0, this.level ? -2 : -1);
    this.game = Rules.replay(this.moves);
    this.next();
  }

  leave() {
    clearTimeout(this.timer);
    this.onChange = () => {};
  }

  apply(index) {
    this.game = Rules.play(this.game, index);
    this.moves = [...this.moves, index];
    const winner = ["X", "O", "draw"].indexOf(this.game.outcome);
    if (winner >= 0) this.score = this.score.with(winner, this.score[winner] + 1);
    this.next();
  }

  next() {
    clearTimeout(this.timer);
    this.onChange();
    if (this.isComputerTurn) {
      this.timer = setTimeout(() => this.apply(Rules.chooseMove(this.game, this.level)), COMPUTER_PAUSE_MS);
    }
  }
}

let match = null;

function show(screen) {
  for (const id of ["home", "lobby", "game"]) $(id).hidden = id !== screen;
  $("back").hidden = screen === "home";
}

function savedMatch() {
  try {
    return JSON.parse(localStorage.getItem(MATCH_STORAGE_KEY));
  } catch {
    return null;
  }
}

/** Keeps the online match, so closing the tab does not end it. */
function saveMatch() {
  const saved = match.toSaved();
  if (saved) localStorage.setItem(MATCH_STORAGE_KEY, JSON.stringify(saved));
  else localStorage.removeItem(MATCH_STORAGE_KEY);
}

function render() {
  if (!match) {
    $("resume-card").hidden = savedMatch() === null;
    return show("home");
  }
  if (match instanceof Online.Match) saveMatch();
  if (match instanceof LocalMatch || match.hasStarted) {
    show("game");
    renderGame();
  } else {
    show("lobby");
    renderLobby();
  }
}

function connectionText() {
  switch (match.status) {
    case "connecting": return "Connecting to the relay…";
    case "waiting":
      if (!match.hasStarted) return "Waiting for your phone…";
      if (match.canClaimWin) return "The other player is still away. Claim the win, or keep waiting.";
      if (match.isAtStake) return "The other player is away. If they are not back in a minute, you can claim the win.";
      return "The other player is not connected. Waiting for them to return…";
    case "reconnecting": return "Connection lost. Reconnecting…";
    case "failed": return FAILURES[match.reason] ?? "The connection failed.";
    case "connected": return match.canClaimWin ? "The other player ran out of time. Claim the win, or keep waiting." : "";
    default: return "";
  }
}

/** Updated every second, apart from the status, which screen readers announce. */
function renderClock() {
  const isTimed = match instanceof Online.Match && match.isAtStake;
  $("clock").hidden = !(match instanceof Online.Match);
  if (!isTimed) {
    $("clock").textContent = "";
    return;
  }
  const seconds = Math.ceil(match.turnMsLeft / 1000);
  $("clock").textContent = `Time to move: ${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;
  if (match.isMyTurn && seconds === 0) $("hint").textContent = "Time is up! Move now, before the other player claims the win.";
}

function forfeitText() {
  if (!match.forfeitedBy) return "";
  return match.forfeitedBy === match.side ? "You left or ran out of time." : "The other player left or ran out of time.";
}

function renderLobby() {
  $("invite").hidden = !(match.isHost && match.status === "waiting");
  $("lobby-key").textContent = match.invite.key;
  $("lobby-relay").textContent = Online.displayRelay(match.invite.relay);
  $("lobby-status").textContent = connectionText();
  drawQr(Online.encodeInvite(match.invite));
}

function drawQr(text) {
  const grid = Qr.encode(text);
  const canvas = $("qr");
  canvas.hidden = grid === null; // Too long an address: the key can still be typed.
  if (!grid) return;
  const margin = 4;
  const scale = 8;
  canvas.width = canvas.height = (grid.length + 2 * margin) * scale;
  const context = canvas.getContext("2d");
  context.fillStyle = "#fff";
  context.fillRect(0, 0, canvas.width, canvas.height);
  context.fillStyle = "#000";
  grid.forEach((row, y) => row.forEach((dark, x) => {
    if (dark) context.fillRect((x + margin) * scale, (y + margin) * scale, scale, scale);
  }));
}

function playerName(player) {
  if (match.level === null) return player;
  if (player === match.side) return `You (${player})`;
  return `${match instanceof LocalMatch ? "Computer" : "Phone"} (${player})`;
}

function statusText() {
  const { outcome, player } = match.game;
  if (outcome === "draw") return "It's a draw";
  if (match.level === null) return outcome ? `${outcome} wins!` : `${player} to move`;
  const isLocal = match instanceof LocalMatch;
  if (outcome) return outcome === match.side ? "You win!" : isLocal ? "Computer wins" : "The other player wins";
  if (player === match.side) return "Your turn";
  return isLocal ? "Computer is thinking…" : "Waiting for their move…";
}

function renderGame() {
  const { game, score } = match;
  const isLocal = match instanceof LocalMatch;
  const isOnHold = !isLocal && match.status !== "connected";

  $("status").textContent = statusText();
  $("status").className = game.outcome === "draw" ? "" : game.outcome || game.player;
  $("hint").textContent = (isLocal ? "" : forfeitText() || connectionText()) ||
    (!match.isMyTurn ? "" : game.forced < 0 ? "Play in any open board" : "Play in the highlighted board");
  ["X", "O"].forEach((player, i) => {
    $(`name-${player}`).textContent = playerName(player);
    $(`score-${player}`).textContent = score[i];
    $(`name-${player}`).parentElement.classList.toggle("active", !game.outcome && game.player === player);
  });
  $("score-draws").textContent = score[2];

  $("undo").hidden = $("restart").hidden = !isLocal || Boolean(game.outcome);
  $("undo").disabled = !match.canUndo;
  $("restart").disabled = match.moves.length === 0;
  $("claim").hidden = !match.canClaimWin;
  $("again").hidden = !game.outcome;
  $("again").disabled = isOnHold;
  renderBoard(game);
  renderClock();
}

/** The 81 buttons are made once and then updated, so keyboard focus survives a move. */
const smallBoards = Array.from({ length: 9 }, (_, board) => {
  const element = document.createElement("div");
  element.setAttribute("role", "group");
  const cells = Array.from({ length: 9 }, (_, cell) => {
    const button = document.createElement("button");
    button.addEventListener("click", () => match?.play(board * 9 + cell));
    element.append(button);
    return button;
  });
  $("board").append(element);
  return { element, cells };
});

function renderBoard(game) {
  smallBoards.forEach(({ element, cells }, board) => {
    const outcome = game.boards[board];
    const isPlayable = match.isMyTurn && Rules.isBoardPlayable(game, board);
    element.className = `small for-${game.player}${isPlayable ? " playable" : ""}${outcome ? " done" : ""}`;
    element.setAttribute("aria-label", `Board ${board + 1}` +
      (outcome === "draw" ? ", drawn" : outcome ? `, won by ${outcome}` : ""));
    setMark(element, outcome === "draw" ? "" : outcome);
    cells.forEach((button, cell) => {
      const index = board * 9 + cell;
      const player = game.cells[index];
      button.className = `cell${index === game.last ? " last" : ""}`;
      button.disabled = !(isPlayable && Rules.isLegal(game, index));
      button.setAttribute("aria-label", `Board ${board + 1}, square ${cell + 1}, ${player || "empty"}`);
      setMark(button, player);
    });
  });
}

const SHAPES = { X: "M22 22 78 78M78 22 22 78", O: "M22 50a28 28 0 1 0 56 0a28 28 0 1 0-56 0" };

function setMark(parent, player) {
  const current = parent.querySelector(":scope > .mark");
  if ((current?.dataset.player ?? "") === player) return;
  current?.remove();
  if (!player) return;
  const namespace = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(namespace, "svg");
  svg.setAttribute("viewBox", "0 0 100 100");
  svg.setAttribute("class", `mark ${player}`);
  svg.dataset.player = player;
  const path = document.createElementNS(namespace, "path");
  path.setAttribute("d", SHAPES[player]);
  svg.append(path);
  parent.append(svg);
}

// ------------------------------------------------------------ buttons

function startOnline(options) {
  if (savedMatch() && !confirm("Start a new game? The unfinished one cannot be continued after that.")) return;
  $("form-error").textContent = "";
  localStorage.setItem(RELAY_STORAGE_KEY, Online.displayRelay(options.invite.relay));
  match = new Online.Match({ ...options, onChange: render, onTick: renderClock });
  render();
}

function leaveMatch() {
  const isRunning = !(match instanceof LocalMatch) && match.hasStarted && match.status !== "failed";
  const cost = match.isAtStake ? "The other player wins this game if you leave now." : "This ends the match for both of you.";
  if (isRunning && !confirm(`Leave the game? ${cost}`)) return;
  if (match instanceof Online.Match) localStorage.removeItem(MATCH_STORAGE_KEY);
  match.leave();
  match = null;
  render();
}

for (const input of document.querySelectorAll('input[name="opponent"]')) {
  input.addEventListener("change", () => { $("computer-options").hidden = chosen("opponent") === "friend"; });
}
$("start").addEventListener("click", () => {
  const level = chosen("opponent") === "computer" ? chosen("level") : null;
  // The first render comes before the constructor returns, so match is set on the next line and drawn then.
  match = new LocalMatch({ level, side: chosen("first") === "you" ? "X" : "O", onChange: () => match && render() });
  render();
});
$("create").addEventListener("click", () => {
  const relay = Online.normalizeRelay($("relay").value);
  if (relay) startOnline({ isHost: true, invite: { key: Online.generateKey(), relay } });
  else $("form-error").textContent = "Enter a relay address like name.ngrok-free.app";
});
$("join").addEventListener("click", () => {
  const key = Online.normalizeKey($("key").value);
  const relay = Online.normalizeRelay($("relay").value);
  const invite = Online.findInvite($("key").value) ?? (key && relay ? { key, relay } : null);
  if (invite) startOnline({ isHost: false, invite });
  else $("form-error").textContent = key ? "Enter a relay address like name.ngrok-free.app" : "Enter the 6-character key, or paste the whole invite";
});
$("resume").addEventListener("click", () => {
  match = Online.Match.resume(savedMatch(), { onChange: render, onTick: renderClock });
  if (!match) localStorage.removeItem(MATCH_STORAGE_KEY);
  render();
});
$("claim").addEventListener("click", () => match.claimWin());
$("back").addEventListener("click", leaveMatch);
$("undo").addEventListener("click", () => match.undo());
$("restart").addEventListener("click", () => match.restart());
$("again").addEventListener("click", () => (match instanceof LocalMatch ? match.restart() : match.playAgain()));
// Staying away can cost the game, so warn before the page is closed.
addEventListener("beforeunload", (event) => {
  if (match instanceof Online.Match && match.hasStarted && match.status !== "failed") event.preventDefault();
});

$("relay").value = localStorage.getItem(RELAY_STORAGE_KEY) ?? "";
render();
