# TicTacs internet relay

Two phones on **different networks** (another house, mobile data) can't reach each other directly,
so they meet through this relay: a small program that passes the game between them.
It works the same when both phones are on one Wi-Fi.

- The relay never sees the game. Everything is encrypted with a key made from the game's
  **secret key**, and the relay only sees a one-way hash of it as the room name.
- One relay serves any number of games (up to 100 at once).
- Only one of you needs to run it, and it can be on the same phone you play on.

> **Already running Card29's relay?** Use that one: both apps speak the same protocol, so enter the
> same address in TicTacs. Free ngrok accounts have one address, so don't run two relays.

`tictacs_relay.py` needs only Python 3.8 or newer, with no extra packages.
Below it runs in **Termux** on an Android phone, with **ngrok** giving it a public address.
It runs the same way on any computer or server.

## 1. Set up ngrok (once)

1. Make a free account at <https://ngrok.com>.
2. In the ngrok dashboard, copy your **authtoken** (<https://dashboard.ngrok.com/get-started/your-authtoken>).
   You don't need to look up your domain: the start script finds it for you.

## 2. Set up Termux (once)

Install Termux from F-Droid or GitHub (the Play Store version is outdated), then:

```bash
pkg update
pkg install python proot resolv-conf curl

# Get the relay: copy this folder to the phone, or download the two files
mkdir -p ~/tictacs-relay && cd ~/tictacs-relay
# (put tictacs_relay.py and start-termux.sh here)
chmod +x start-termux.sh

# Get ngrok for ARM phones, and log in with your authtoken
curl -LO https://bin.equinox.io/c/bNyj1mQVY4c/ngrok-v3-stable-linux-arm64.tgz
tar xzf ngrok-v3-stable-linux-arm64.tgz && rm ngrok-v3-stable-linux-arm64.tgz
./ngrok config add-authtoken YOUR_AUTHTOKEN
```

If the ngrok download link no longer works, get the "Linux ARM64" download from
<https://ngrok.com/download>.

## 3. Start it

```bash
cd ~/tictacs-relay
./start-termux.sh
```

The script starts the relay and ngrok, asks ngrok which public address it got, and shows it:

```
 Relay is online.
 In TicTacs, use this relay address:  your-name.ngrok-free.app
```

It saves the address in `.ngrok-domain`, so later runs use the same one. Free ngrok accounts
get one fixed dev domain, so the address normally never changes.

- Use a particular domain: `./start-termux.sh other-name.ngrok-free.app` (saved for next time).
- Forget the saved address and detect it again: `./start-termux.sh --detect`.
- ngrok's own messages go to `ngrok.log` in the same folder.

### Finding your ngrok domain by hand

If you'd rather look it up yourself:

- **Dashboard:** <https://dashboard.ngrok.com/domains> lists your domain.
- **From Termux**, while ngrok is running (in another Termux session):
  ```bash
  curl -s http://127.0.0.1:4040/api/tunnels | grep -o 'https://[^"]*'
  ```
- **From ngrok's screen:** run `./ngrok http 8765` and read the `Forwarding` line,
  e.g. `https://your-name.ngrok-free.app -> http://localhost:8765`.
- **With an ngrok API key** (dashboard → API Keys):
  ```bash
  ./ngrok config add-api-key YOUR_API_KEY
  ./ngrok api reserved-domains list
  ```

Leave Termux open. The script keeps the phone awake (`termux-wake-lock`) and stops
both programs when you press Ctrl+C. To check it from anywhere, open
`https://your-name.ngrok-free.app` in a browser: it should say *TicTacs relay is running*
(ngrok may show its own warning page first; tap through it).

If the script says your domain is still in use (`ERR_NGROK_334`), an ngrok from an earlier run is
still going: stop it with `pkill -x ngrok` and start again. In ngrok's log, `no usable hardware
address found` and `can't bind default web address` are harmless on Android.

If ngrok says something like `lookup ... connection refused`, it can't find Termux's DNS
settings. The script works around this with `proot` when `proot` and `resolv-conf` are installed.

## 4. Play

- **Create:** *Play online → Create*, enter the relay address (`your-name.ngrok-free.app`) and tap
  *Create game*. When the QR code appears, the game is online.
- **Join:** *Play online → Join → Scan QR code*. The code holds the key and the relay address, so there is
  nothing to type. If your friend is far away, tap *Share invite* and let them paste the message.

## Limits to know

- **ngrok's free plan** includes a monthly data allowance. A TicTacs move is well under 1 KB, so play
  hardly uses it. ngrok's dashboard shows how much is left.
- The relay phone must stay **on, online and awake**. If Termux is closed, the phone sleeps
  or loses signal, both players see "Reconnecting" and carry on once the relay is back.
- The relay is open to anyone who knows its address, but they can only join a game if they
  know its secret key.

## Options

```
python tictacs_relay.py [--host 127.0.0.1] [--port 8765] [--verbose]
```

`--verbose` logs why each connection ends, which helps when someone can't join.
