#!/usr/bin/env python3
"""
TicTacs internet relay.

Lets TicTacs players on different networks play together: every phone keeps
one WebSocket open to this relay, and the relay passes data between a game's
host and its guests. It only sees encrypted bytes: the phones encrypt
everything with a key made from the game's secret key, and the room name it
sees is a one-way hash of that key.

Needs only Python 3.8+ (no extra packages), so it runs on a bare Termux:

    python3 tictacs_relay.py [--port 8765] [--host 127.0.0.1]

Put it on the internet with a tunnel, e.g. `ngrok http 8765`, and enter the
tunnel's address (wss://...) in the app. See README.md in this folder.

Protocol (all on one WebSocket per phone):
  first text message, phone -> relay:
      {"t": "host", "room": R, "v": 1}     open room R (one host per room)
      {"t": "join", "room": R, "v": 1}     join room R as a guest
  text messages, relay -> phone:
      {"t": "ok"}                          accepted
      {"t": "error", "reason": "..."}      refused: taken, no_room, full, busy, bad, version
      {"t": "open", "id": N}               to the host: guest N arrived
      {"t": "close", "id": N}              to the host: guest N left
  text message, host -> relay:
      {"t": "kick", "id": N}               disconnect guest N
  binary messages:
      host -> relay:  [N][data]            relay -> guest N: [data]
      guest -> relay: [data]               relay -> host:    [N][data]
When the host leaves, the room closes and all its guests are disconnected.

This is the same protocol as Card29's relay, so one relay can serve both apps.
"""

import argparse
import asyncio
import base64
import hashlib
import json
import logging
import os
import re
import struct
import time

PROTOCOL_VERSION = 1
MAX_ROOMS = 100
MAX_GUESTS_PER_ROOM = 8
MAX_MESSAGE = 64 * 1024
PING_INTERVAL = 20
IDLE_TIMEOUT = 60
HANDSHAKE_TIMEOUT = 10
ROOM_PATTERN = re.compile(r"^[0-9a-f]{16,64}$")
WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

OP_CONT, OP_TEXT, OP_BINARY, OP_CLOSE, OP_PING, OP_PONG = 0x0, 0x1, 0x2, 0x8, 0x9, 0xA

log = logging.getLogger("tictacs-relay")


class Closed(Exception):
    pass


class WebSocket:
    """The server side of one WebSocket (RFC 6455), just enough for the relay."""

    def __init__(self, reader, writer, peer):
        self.reader = reader
        self.writer = writer
        self.peer = peer
        self.last_seen = time.monotonic()
        self.closed = False
        self._lock = asyncio.Lock()

    async def send(self, opcode, payload):
        if self.closed:
            return
        header = bytes([0x80 | opcode])
        length = len(payload)
        if length < 126:
            header += bytes([length])
        elif length < 65536:
            header += bytes([126]) + struct.pack("!H", length)
        else:
            header += bytes([127]) + struct.pack("!Q", length)
        async with self._lock:
            try:
                self.writer.write(header + payload)
                await self.writer.drain()
            except (ConnectionError, OSError):
                self.closed = True

    async def send_text(self, obj):
        await self.send(OP_TEXT, json.dumps(obj, separators=(",", ":")).encode())

    async def send_binary(self, data):
        await self.send(OP_BINARY, data)

    async def receive(self):
        """Returns (opcode, payload) for the next text or binary message."""
        message, message_op = b"", None
        while True:
            head = await self.reader.readexactly(2)
            fin, opcode = head[0] & 0x80, head[0] & 0x0F
            masked, length = head[1] & 0x80, head[1] & 0x7F
            if length == 126:
                length = struct.unpack("!H", await self.reader.readexactly(2))[0]
            elif length == 127:
                length = struct.unpack("!Q", await self.reader.readexactly(8))[0]
            if length > MAX_MESSAGE or not masked:
                raise Closed("bad frame")
            mask = await self.reader.readexactly(4)
            data = bytearray(await self.reader.readexactly(length))
            for i in range(length):
                data[i] ^= mask[i % 4]
            self.last_seen = time.monotonic()

            if opcode == OP_PING:
                await self.send(OP_PONG, bytes(data))
                continue
            if opcode == OP_PONG:
                continue
            if opcode == OP_CLOSE:
                await self.send(OP_CLOSE, bytes(data[:2]))
                raise Closed("closed by peer")
            if opcode in (OP_TEXT, OP_BINARY):
                message_op, message = opcode, bytes(data)
            elif opcode == OP_CONT and message_op is not None:
                message += bytes(data)
            else:
                raise Closed("bad opcode")
            if len(message) > MAX_MESSAGE:
                raise Closed("message too big")
            if fin:
                return message_op, message

    async def close(self):
        if self.closed:
            return
        await self.send(OP_CLOSE, struct.pack("!H", 1000))
        self.closed = True
        try:
            self.writer.close()
        except (ConnectionError, OSError):
            pass


class Room:
    def __init__(self, name, host):
        self.name = name
        self.host = host
        self.guests = {}  # id -> WebSocket
        self.next_id = 1

    def add_guest(self, ws):
        for _ in range(255):
            guest_id = self.next_id
            self.next_id = self.next_id % 255 + 1
            if guest_id not in self.guests:
                self.guests[guest_id] = ws
                return guest_id
        return None


rooms = {}


async def handshake(reader, writer):
    """Reads the HTTP upgrade. Returns True for a WebSocket, False after answering plain HTTP."""
    request = await asyncio.wait_for(reader.readuntil(b"\r\n\r\n"), HANDSHAKE_TIMEOUT)
    lines = request.decode("latin-1").split("\r\n")
    headers = {}
    for line in lines[1:]:
        if ":" in line:
            key, value = line.split(":", 1)
            headers[key.strip().lower()] = value.strip()
    key = headers.get("sec-websocket-key")
    if headers.get("upgrade", "").lower() != "websocket" or not key:
        body = b"TicTacs relay is running.\n"
        writer.write(
            b"HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: "
            + str(len(body)).encode() + b"\r\nConnection: close\r\n\r\n" + body
        )
        await writer.drain()
        return False
    accept = base64.b64encode(hashlib.sha1((key + WS_GUID).encode()).digest()).decode()
    writer.write(
        (
            "HTTP/1.1 101 Switching Protocols\r\n"
            "Upgrade: websocket\r\nConnection: Upgrade\r\n"
            f"Sec-WebSocket-Accept: {accept}\r\n\r\n"
        ).encode()
    )
    await writer.drain()
    return True


async def keep_alive(ws):
    """Pings the phone, and drops it if it has gone silent."""
    while not ws.closed:
        await asyncio.sleep(PING_INTERVAL)
        if time.monotonic() - ws.last_seen > IDLE_TIMEOUT:
            await ws.close()
            return
        await ws.send(OP_PING, b"")


async def serve_host(ws, room):
    while True:
        opcode, data = await ws.receive()
        if opcode == OP_BINARY:
            if len(data) < 1:
                continue
            guest = room.guests.get(data[0])
            if guest is not None:
                await guest.send_binary(data[1:])
        else:
            try:
                message = json.loads(data)
            except ValueError:
                continue
            if message.get("t") == "kick":
                guest = room.guests.pop(message.get("id"), None)
                if guest is not None:
                    await guest.close()


async def serve_guest(ws, room, guest_id):
    while True:
        opcode, data = await ws.receive()
        if opcode == OP_BINARY and room.guests.get(guest_id) is ws:
            await room.host.send_binary(bytes([guest_id]) + data)


async def handle(reader, writer):
    peer = writer.get_extra_info("peername")
    ws = None
    room = None
    role = None
    guest_id = None
    pinger = None
    try:
        if not await handshake(reader, writer):
            return
        ws = WebSocket(reader, writer, peer)
        pinger = asyncio.ensure_future(keep_alive(ws))

        opcode, data = await asyncio.wait_for(ws.receive(), HANDSHAKE_TIMEOUT)
        try:
            hello = json.loads(data) if opcode == OP_TEXT else {}
        except ValueError:
            hello = {}
        name = str(hello.get("room", ""))
        role = hello.get("t")
        if hello.get("v") != PROTOCOL_VERSION:
            await ws.send_text({"t": "error", "reason": "version"})
            return
        if role not in ("host", "join") or not ROOM_PATTERN.match(name):
            await ws.send_text({"t": "error", "reason": "bad"})
            return

        if role == "host":
            if name in rooms:
                await ws.send_text({"t": "error", "reason": "taken"})
                return
            if len(rooms) >= MAX_ROOMS:
                await ws.send_text({"t": "error", "reason": "busy"})
                return
            room = Room(name, ws)
            rooms[name] = room
            await ws.send_text({"t": "ok"})
            log.info("room %s… opened (%d rooms)", name[:6], len(rooms))
            await serve_host(ws, room)
        else:
            room = rooms.get(name)
            if room is None:
                await ws.send_text({"t": "error", "reason": "no_room"})
                return
            if len(room.guests) >= MAX_GUESTS_PER_ROOM:
                await ws.send_text({"t": "error", "reason": "full"})
                return
            guest_id = room.add_guest(ws)
            if guest_id is None:
                await ws.send_text({"t": "error", "reason": "full"})
                return
            await ws.send_text({"t": "ok"})
            await room.host.send_text({"t": "open", "id": guest_id})
            await serve_guest(ws, room, guest_id)
    except (Closed, asyncio.IncompleteReadError, asyncio.TimeoutError, asyncio.LimitOverrunError,
            ConnectionError, OSError, ValueError) as error:
        log.debug("%s: connection ended (%s: %s)", peer, type(error).__name__, error)
    finally:
        if pinger is not None:
            pinger.cancel()
        if room is not None and role == "host" and rooms.get(room.name) is room:
            del rooms[room.name]
            for guest in list(room.guests.values()):
                await guest.close()
            log.info("room %s… closed (%d rooms)", room.name[:6], len(rooms))
        elif room is not None and guest_id is not None and room.guests.get(guest_id) is ws:
            del room.guests[guest_id]
            await room.host.send_text({"t": "close", "id": guest_id})
        if ws is not None:
            await ws.close()
        else:
            try:
                writer.close()
            except (ConnectionError, OSError):
                pass


async def main():
    parser = argparse.ArgumentParser(description="TicTacs internet relay")
    parser.add_argument("--host", default=os.environ.get("TICTACS_RELAY_HOST", "127.0.0.1"),
                        help="address to listen on (default 127.0.0.1, which is enough for ngrok)")
    parser.add_argument("--port", type=int, default=int(os.environ.get("TICTACS_RELAY_PORT", "8765")))
    parser.add_argument("--verbose", action="store_true", help="also log why each connection ends")
    args = parser.parse_args()
    logging.basicConfig(level=logging.DEBUG if args.verbose else logging.INFO, format="%(asctime)s %(message)s")
    server = await asyncio.start_server(handle, args.host, args.port)
    log.info("TicTacs relay listening on %s:%d", args.host, args.port)
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
