# App Usage Techniques

## The Rules
  - The big board is made of nine small tic-tac-toe boards. X always moves first.
  - Get three in a row on a small board to win it.
  - Win three small boards in a row to win the game.
  - The square you pick decides where your opponent plays next. If you pick a top-right square, they must play in the top-right board.
  - If that board is already won or full, they can play in any open board.
  - If every board is finished and no one has three in a row, the game is a draw.

## Navigating the App

### Home Screen
  - **Opponent**: play against the computer, or with a friend on the same phone.
  - **Difficulty**: Easy, Medium or Hard. Only shown for the computer.
  - **First move**: choose whether you or the computer starts. Whoever starts plays X.
  - **Start game** begins a new game.
  - **Continue game** appears if you left a game before it was finished.
  - **Play online** plays with a friend on another phone.
  - **How to play** shows the rules.

>  _Note_: Changing any of the three options ends the unfinished game and resets the score.

### Game Screen
  - The boards you can play in are outlined in your colour. Tap an empty square in one of them.
  - The last move has a lighter background.
  - A finished board shows a large X or O. A drawn board is only dimmed.
  - The cards at the top show the score. The outlined card shows whose turn it is.
  - **Undo** takes back the last move. Against the computer, it takes back your move and its reply. A finished game cannot be undone.
  - **Restart** clears the board and keeps the score.
  - **Play again** appears when the game is over.
  - The left arrow takes you back to the home screen without ending the game.

>  _Note_: The game and score are kept while the app is open or in the background. They are lost when you swipe the app away from the recent apps list.

### Play Online
You and your friend can be on any network. Both phones meet at a relay, a small program that one of you runs, for example in Termux with ngrok. See [relay/README.md](relay/README.md) to set it up once.

**To create a game**
  - Tap **Play online**, enter the relay address, choose who moves first and tap **Create game**. The address is remembered.
  - Let your friend scan the QR code, or tap **Share invite** to send it as a message.

**To join a game**
  - Tap **Play online**, then **Join**, then **Scan QR code**. You can also scan the code with the phone's own camera and tap **Join game**.
  - If you got a message, copy all of it and paste it into **Secret key or pasted invite**.
  - Or type the secret key and the relay address.

**While playing**
  - If a phone loses its connection, the board waits and the game carries on when it is back.
  - If your friend closed the app, tap **Show invite** so they can join again.
  - There is no undo or restart online. After a game, either of you can tap **Play again**.
  - If you leave during a game, your friend wins it.
  - If a player closes the app or loses their connection, the other waits. After a minute away, the win can be claimed with **Claim win**. It is only offered to a player whose own connection works.
  - Each move has a 2-minute clock, starting with the second move of a game. When it runs out, the other player can claim the win. A late move still counts if they have not claimed it. Reconnecting does not reset the clock.
  - If the app was closed, just open it again to continue. If the win was claimed meanwhile, you see that you lost that game, and can play again.

### On a Computer
Open `web/index.html` in a browser. Nothing needs to be installed.
  - **On this computer** plays against the computer or a friend at the same keyboard.
  - **With a phone** plays against the app. Enter the relay address and tap **Create game and show QR code**, then scan the code in the app. Or create the game on the phone and enter its secret key here.
  - If the tab is closed during an online game, open the page again and click **Continue game**.
