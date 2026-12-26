# Change log

All notable changes to this project are documented in this file.

## [1.1.0] - 26-12-2026

### Added
- play online with a friend on another phone, on any network, through a small relay you run yourself, e.g. in Termux with ngrok (see `relay/README.md`). The relay only passes encrypted data, and Card29's relay works too
- join by scanning the QR code on your friend's phone, in TicTacs or with the phone's own camera
- share an invite as a message, or type the 6-character secret key
- a dropped connection reconnects by itself and the game carries on
- quitting does not save a losing game: leaving gives it up, and a player who stays away for a minute can have the win claimed against them
- online moves have a 2-minute clock, so stalling does not work either: when it runs out, the other player can claim the win. Reconnecting does not reset it
- a match survives the app being closed: open TicTacs again within a day to continue
- a web version for computers (`web/index.html`): play against the computer, share the keyboard with a friend, or play against someone using the app

### Changed
- TicTacs now uses the internet permission for online play, and asks for the camera when you scan a QR code. Everything else still works offline

## [1.0.0] - 26-12-2026

### Added
- super tic-tac-toe: nine small boards, where the square you pick decides which board your opponent plays in next
- play against the computer on Easy, Medium or Hard, and choose who moves first
- play with a friend on the same phone
- undo and restart
- running score of wins and draws
- leave a game and continue it from the home screen
- built-in rules under **How to play**
- portrait and landscape layouts
- screen reader descriptions for every square and board
