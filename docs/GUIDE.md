# MChess: the full guide

Everything the mod does, in detail. For the short version see the [README](../README.md).

MChess is a complete chess board for Minecraft **1.21.11** (Fabric).

- Full rules: castling, en passant, promotion (with under-promotion), check, checkmate, stalemate,
  threefold repetition, the 50-move rule and insufficient material.
- Play against the built-in computer (five levels) or pass-and-play with a friend on the same screen.
- **Play another player on a server**: a Chess Board block is a shared table. Both players click it,
  take a seat, agree on the clock and press Ready. The server checks every move and runs the clocks.
- The block shows the game: turned 3D pieces stand on it in the current position, for everyone nearby -
  a knight with a horse's head, a rook with battlements, a king with a golden cross - each side with a
  second colour on its base and collars, so they can be told apart from a few blocks away and in third person.
  They slide to their new square, the last move is tinted, and you hear the pieces being put down.
- **Chess Chairs**: stand one on each side of a board and it becomes a table. Whoever plays is sat down
  at it, facing the board.
- If you have closed the board while it is your opponent's turn, a line above the hotbar tells you when
  they have moved ("Your move! Ben played Nf3").
- A **Large Chess Board**, three blocks by three, for when the game should be readable from across a room.
- A **Chess Display**: a screen for the wall, as big as you build it, that is connected to a board and shows
  its game flat, the way you see it when you open the board - so a whole room can follow along.
- **Leagues and tournaments**: a **Leaderboard** block keeps a rating for everyone who joins its league,
  runs round-robin and knockout tournaments, and shows the table on its screen. Chess boards nearby play for it.
- A **showcase world**, the [MChess Arena](#the-showcase-world-mchess-arena): a tournament building with a
  playing hall under a glass roof and a theatre of 200 seats for the final, to walk around in and to take
  over for your own tournaments.
- **Chess960** (Fischer random chess) on every board, with all 960 starting positions.
- **Premoves**: choose your reply while your opponent is still thinking.
- A **chess book**: every game you finish is kept, and the computer goes over it with you afterwards. It
  marks the moves it does not like and shows what it would have played instead.
- Chess clocks with increment (bullet to classical presets), low-time warning, loss on time.
- 17 board themes (8 flat colour themes, 9 made from Minecraft block textures) plus a custom two-colour theme.
- 8 piece sets from Lichess, redrawn as crisp pixel art and always scaled by a whole number, so they never blur.
- Arrows and circles: right-drag draws an arrow, right-click circles a square.
- Move list in algebraic notation, history browsing, undo, board flip, PGN export to the clipboard.
- Real recorded chess sounds.

There are two boards:

- **Your own board** (K key) is private to your client: computer opponent or pass-and-play. It needs the
  mod only on your client.
- **The Chess Board block** is shared. Its game lives on the server, so the server needs the mod too
  (single-player and "Open to LAN" worlds have both), and so does every player who wants to use it.

## Installing

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) 0.17.3 or newer for Minecraft 1.21.11.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11 in your `mods` folder.
3. Put `mchess-1.6.0.jar` in your `mods` folder (if you build it yourself, it is in `build/libs/`).
   On a server, the server and every player need the same version.

![Arrows and circles](screenshots/arrows.png)

![The pieces on a Chess Board block](screenshots/pieces.png)

![The Large Chess Board](screenshots/large_board.png)

![A chess table with a chair on each side](screenshots/chairs.png)

![The chess table lobby](screenshots/lobby.png)

![A leaderboard, eight blocks put together](screenshots/leaderboard.png)

![A Chess Display: the game on the wall](screenshots/display.png)

![The MChess Arena showcase world](screenshots/arena.png)

## Using it

- Press **K** anywhere in the game (rebindable under Options > Controls > Key Binds > MChess), or
- craft a **Chess Board** block and right-click it:

  ```
  White Wool  Black Wool
  Black Wool  White Wool
  Any wooden slab x2
  ```

- or craft a **Large Chess Board**: a Chess Board in the middle of the crafting table with a wooden slab
  in each of the eight slots around it.
- **Chess Chairs** to sit on are described under [Chairs](#chairs).
- The **Chess Book** that holds your games is described under [The chess book](#the-chess-book).

| Action | How |
|---|---|
| Move a piece | Click it, then click the target - or drag and drop |
| Premove | Do the same while it is not your turn; right-click the board to take it back |
| Castle in Chess960 | Move the king onto your own rook |
| Draw an arrow | Right-drag from one square to another |
| Circle a square | Right-click it |
| Arrow colours | Green (plain), red (Shift), blue (Ctrl), yellow (Alt) |
| Remove one arrow | Draw it again |
| Clear all arrows | Left-click the board, or press X |
| Browse the game | Left / Right arrow keys, Home / End, or click a move in the list |
| Flip the board | F |
| Undo | Ctrl+Z or the Undo button |
| Copy the game as PGN | Ctrl+C or the PGN link |
| Open the chess book | B or the Book link |
| Close | Esc, K or the inventory key |

The game in progress (including the clocks) is saved when you close the board and restored next time.

### Playing someone else: the Chess Board block

1. Place a Chess Board. Whoever places it has White's side of the board in front of them.
2. Both players right-click the block. Everyone who does sees the same **chess table**:
   - **Sit as White / Sit as Black** - take a seat (press your seat again to stand up).
   - **CPU** - put the computer in a seat instead; press again for a stronger level.
   - **Clock** - step through the time controls with `<` and `>`. The seated players decide.
   - **Standard chess / Chess960** - the kind of chess (see [Chess960](#chess960) below).
   - **Ready** - the game starts when both players have pressed it. Changing a seat or the clock
     clears it, so nobody is surprised by a setting they did not agree to.
3. Play. Moves are checked by the server and the clocks run there, so closing the screen, lag or a
   modified client cannot bend the rules. You can close the board and come back; the game stays on the block.

| Button | On a Chess Board block |
|---|---|
| Draw | Offers a draw; the opponent's button turns into **Accept**. A move declines the offer. |
| Resign | Gives up the game (press twice). |
| Undo | Only against the computer, or when you hold both seats. |
| Abort | Abandons the game: against the computer, before both sides have moved, or when your opponent has left the server. |
| New | After the game: back to the seats for a rematch. |

### The Large Chess Board

It is the same board, three blocks wide and three deep, and it works exactly like the small one: same
table, same buttons, same rules. Click any part of it to open the game.

- It needs a free space of 3 by 3 blocks. Aim at the floor in front of you: the board spreads out away
  from you, with White's side at your feet. If something is in the way, nothing is placed and a line above
  the hotbar says so.
- Breaking any one of its nine blocks takes up the whole board and drops it as one item.
- Pistons cannot push it.

![Both boards side by side](screenshots/both_boards.png)

### Chairs

A **Chess Chair** turns a board into a table to sit down at. Craft two from planks and sticks:

```
Planks
Planks  Planks  Planks
Stick           Stick
```

Put one chair on **White's side** of a board and one on **Black's side**:

- if the board lies on the ground, right next to it;
- if the board stands on a block - a table - next to that block, on the floor.

The chair turns to face the board, and its cushion turns white or black to show whose it is. It does not
matter whether the chair or the board is put down first. (Anywhere else it is an ordinary chair with a green
cushion, which you can sit on just the same.)

| To | Do this |
|---|---|
| Sit down at the board | **Right-click the board.** If you already play there you are sat on your chair. Otherwise, while the game has not begun, you get the free chair nearest to you - and that side of the game. Two players walk up, right-click the board, and sit facing each other. |
| Pick your side yourself | **Sit as White / Sit as Black** in the lobby sits you on that chair. Pressing your seat again stands you up. |
| Sit on a particular chair | Right-click the chair. On a board's chair that also takes that side of the game, while it is free. |
| Get up | Sneak. Your game goes on: right-click the board to sit down again. |

- You sit facing the board, and can turn your head but not your back to it.
- A Large Chess Board has room for a chair in front of each of the three blocks of White's edge and of
  Black's; the chair in the middle is used first.
- Breaking a chair gets up whoever sits on it. Taking the board away turns the cushions green again.
- Chairs change nothing about the rules: a board without chairs works as before, and nobody has to sit to play.

![Seen from the chair](screenshots/from_the_chair.png)

![Sitting at a Large Chess Board](screenshots/seated.png)

### A screen on the wall: the Chess Display

A **Chess Display** is connected to a chess board and shows its game as a flat picture - the board you see
when you open it, but upright, lit and as big as you like, so that people standing around or sitting in rows
can follow a game without crowding the table. Craft four from a block of glass surrounded by planks:

```
Planks  Planks  Planks
Planks  Glass   Planks
Planks  Planks  Planks
```

1. **Build the screen.** Put Chess Displays next to and on top of each other; the screen faces you. Displays
   that touch and face the same way grow into one screen with one frame, like Leaderboards do.
2. **It connects itself.** A new screen shows the nearest Chess Board or Large Chess Board within 16 blocks,
   and a line above the hotbar tells you so. It works the other way round too: a board put down near a
   blank screen appears on it.
3. **Or pick the board yourself.** Right-click the screen. The menu lists every board within 64 blocks with
   who is playing on it; click one to show it. **Seen from: White / Black** turns the board round, and
   **Show nothing** blanks the screen.

![The menu of a Chess Display](screenshots/display_menu.png)

The shape of the screen decides what is on it:

| Shape | Shows |
|---|---|
| Square (1 block, 3 by 3, ...) | The board, from edge to edge |
| Taller than wide (3 by 4, 5 by 6, ...) | The board with a line above and below it: the two players and their clocks, and the score once the game is over |
| Wider than tall (5 by 3, 7 by 4, ...) | The board on the left, and beside it the players, the clocks, the moves and how the game ended |

![Three screens showing one game](screenshots/display_shapes.png)

- The picture follows the game move by move: the piece slides to its square, the last move stays tinted and
  a king in check is marked.
- Everybody sees it with **their own** board theme and piece set, the ones chosen in the options. "Animate
  moves", "Highlight last move" and the coordinates follow the options too.
- Any number of screens can show the same board, and a screen need not hang next to its board - in the
  [showcase world](#the-showcase-world-mchess-arena) the hall follows the final that is played in the theatre.
- The screen is lit from within, so it can be read in a dark room, and it is drawn from up to 96 blocks away.
- **No signal** means that the board has been taken away, or is so far from *you* that your game has not
  loaded it. The screen remembers where its board was: put a board back there and the picture returns.
- A screen is part of the building. Whoever may build can change what it shows, from up to 8 blocks away;
  players in adventure mode can look, but not change it.

![A wide screen: the board, the clocks and the moves](screenshots/display.png)

### What you notice without opening the board

- The pieces are drawn in full detail when you are near and more simply from far away, so a room full of
  boards costs little.
- The piece that was just moved slides to its square (knights hop, a captured piece is flattened), and the
  two squares of the last move stay tinted. "Animate moves" and "Highlight last move" in the options
  switch these off, for the screen and the blocks alike.
- Moves, captures, checks and the start and end of a game are heard from the board itself, up to about
  16 blocks away. They use the mod's volume setting and Minecraft's "Blocks" volume.
- If you sit at a board and have closed its screen, you are told above the hotbar when the game starts,
  when it is your turn, when you are offered a draw and how the game ended - also when you have walked further away, as long
  as that part of the world is still loaded for you.

![Told that it is your move](screenshots/your_move.png)

Other things worth knowing:

- Anyone else who opens the block watches the game live. The pieces on the block itself follow it too.
- One player may take both seats (pass-and-play on the block), and one player plus the computer works as well.
- A seat in the lobby is yours while you stay within 32 blocks; walk off and somebody else can take it.
  A game in progress keeps its players, and its clocks keep running while the chunk is loaded.
- The game is saved with the world. Breaking the block ends it.
- A Chess Board block never pauses a single-player world (it could not run its own game if it did).

## Chess960

Chess960 (Fischer random chess) is ordinary chess with the pieces on the back rank shuffled: one of 960
set-ups, the same for both sides. Every board can play it.

- **Your own board**: New Game > **Chess: Chess960**. Every new game draws a new position.
- **A Chess Board block**: press the button that says **Standard chess** in the lobby. It turns into
  **Chess960** with the number of the position that was drawn, and **Shuffle** draws another one. Both
  players see the position on the board before they press Ready.
- **Castling** ends where it always does: king on g1 and rook on f1, or king on c1 and rook on d1. To
  castle, **move the king onto your own rook** (a ring marks the rook when castling is possible).
- Before the first move the move list shows the number of the starting position, and the PGN you copy
  carries the `Variant` and `FEN` tags, so other chess programs open the game correctly.

![A Chess960 game](screenshots/chess960.png)

## Premoves

While your opponent (or the computer) is thinking you can already make your next move. It is marked in
blue and waits; the moment it is your turn it is played, and your clock hardly moves.

- If the move has become impossible by then (your piece was taken, something is in the way, you are in
  check), it is simply dropped.
- **Right-click** the board to take a premove back. Making another one replaces it.
- A pawn that premoves to the last rank becomes a queen.
- Premoves work on your own board and on the Chess Board blocks. The server only ever sees an ordinary move
  at the ordinary time. Switch them off with **Premoves** in the options.

![A premove, waiting for the opponent](screenshots/premove.png)

## The chess book

Every game you finish is written into your **chess book**, and the computer will go over any of them with
you afterwards: it marks the moves it does not like and shows what it would have played instead. It is the
quickest way to find out where a game went wrong.

![The chess book](screenshots/book.png)

### Opening it

- On any board, click **Book** at the right of the status line, next to PGN, or press **B**.
- Or craft a **Chess Book** and use it (right-click) wherever you are:

  ```
  Book + White Wool + Black Wool, anywhere in the crafting grid
  ```

Both open the same book. It is a file on your own computer (`config/mchess-book.json`) and not something a
server keeps. So it holds the games from your own board and from Chess Board blocks alike, from every world
and every server, and nobody else can look into it. The Chess Book item holds nothing itself: lose it and
your games are still there.

### What is kept

- A game is written down the moment it ends, once both sides have moved. On your own board that is every
  game; on a Chess Board block it is every game you sat in. Games you only watched are not kept by themselves.
- Any other game you can keep by hand: a game that is still going, or one you watched. Open the book from
  that board and press **Keep this game** at the top. Press it again later and the same entry is brought up
  to date, it is not written a second time.
- If you would rather choose yourself, turn off **Keep finished games** in the options. Then only that
  button writes anything down.
- The book holds the 500 newest games. After that the oldest one makes room.

The list shows the day, the players, the number of moves and the result, newest first. The bar at the left
is green for a game you won and red for one you lost. Click a game to pick it. **Review** opens it (so does
a double-click, or Enter), **Copy PGN** puts it on the clipboard for another chess program, and **Delete**
throws it out - that one wants a second press, because it cannot be undone.

### Going over a game

![Going over a game: the blunder, and what the computer would have played](screenshots/review.png)

The game opens on the ordinary board at its first move, seen from the side you played. Nothing can be moved
here. You step through it as through any game: arrow keys, Home and End, or a click on a move in the list.

In the meantime the computer looks at every position, for about half a second each, starting with the ones
you are looking at. The thin line under its remarks fills up as it goes. What it finds is kept with the
game, so the second time it is there at once.

| You see | It means |
|---|---|
| **?!** after a move, in yellow | An inaccuracy: there was something a little better |
| **?** in orange | A mistake |
| **??** in red | A blunder: this one may well have cost the game |
| The box under the move list | The move that was just made on the board, and under it what the computer would have played: "Blunder. Better: Qe7". "The computer's choice too" means you found its move. |
| The number at the right of that box | How the game stands after the move. `+1.3`: White is better by about a pawn and a third. `-0.4`: Black is a little better. `#3`: White mates in three. `#-3`: Black does. |
| A light blue arrow on the board | The better move, drawn over the position you are looking at |
| `1?! 0? 2??` beside a player's name | How many of each mark that player collected |

- **Next mistake** (or N) jumps to the next marked move. In a game you played it stops only at your own
  moves, since those are the ones you can do something about.
- **Arrows: On / Off** hides the arrow, for when you want to find the better move yourself before you look.
- **Book** (or B, or Esc) goes back to the list.

A move is judged by what it does to your chances of winning, not by counting pawns: the computer compares
how the game stood before the move, with its own best reply, and how it stood afterwards. Giving a pawn
away matters a great deal in a level game and hardly at all when you are a queen up, and this way the two
are told apart.

Keep in mind who is talking. This is the mod's own small engine, and it looks at each position for half a
second. It sees pieces left hanging, missed mates and simple tactics reliably, and those decide most games.
On quiet positional moves its opinion is worth less, and a strong player will now and then disagree with it
and be right.

## Leagues and tournaments: the Leaderboard block

A **league** is a list of players with a rating each. Chess boards are linked to it, and every game two of
its members play on a linked board is entered by itself. A league can also run a tournament. The
**Leaderboard** block is its notice board in the world and the place where you manage it.

Craft four Leaderboards from a gold ingot surrounded by planks:

```
Planks  Planks      Planks
Planks  Gold Ingot  Planks
Planks  Planks      Planks
```

### Starting a league

1. Put a Leaderboard down. Its screen faces you.
2. Right-click it, type a name and press **Create league**. You are its **organiser** and its first member.
3. Every Chess Board and Large Chess Board within 16 blocks now plays for the league (the chat tells you
   how many). Boards you put down near the leaderboard later link themselves too.
4. The other players right-click the leaderboard and press **Join league**.

From now on a game counts when **both players are members and the board is linked**. Games against the
computer, against yourself, or against somebody who has not joined are ordinary games. The lobby of a
linked board says which of these you are about to play.

Everybody starts at a rating of 1200. After each game the winner takes points from the loser (more for
beating a stronger player; the usual Elo formula with K = 32). Both players see the result and their new
ratings in the chat, and the result of a tournament game is told to every member who is online.

![The league screen](screenshots/league_screen.png)

### Bigger leaderboards

Leaderboards that touch and face the same way grow into **one screen** with one frame. Build it as big as
you like:

| Size | Shows |
|---|---|
| 1 block | The name of the league and its first five players with their ratings |
| 2 wide | Places and the number of games as well |
| 3 wide | Wins, draws and losses (or points, games, tie-break and rating in a tournament) |
| 4 wide or more | The games on the right: the pairings still to be played, then the latest results |
| Each extra row of blocks | Eight more lines, so eight more players |

Your own name is green. A Leaderboard that you add to a screen shows that screen's league at once.

Several leaderboards can show the same league: right-click a blank one that stands apart and pick the
league from the list. Breaking a leaderboard never deletes its league.

### The three kinds of league

The organiser chooses on the **Manage** tab:

- **Ladder** - no tournament. Every game between two members is rated, and the leaderboard lists the
  players by rating. Good for a club that simply wants to know who is best.
- **Round robin** - everybody plays everybody once, in any order. A win is 1 point, a draw ½. Ties are
  split by the Sonneborn-Berger score, then by rating. Up to 16 players.
- **Knockout** - the loser of each pairing is out. The players are seeded by their place on the
  leaderboard, the best ones skip the first round if the numbers do not work out, and a drawn game is
  played again.

### Running a tournament

1. Everybody who wants to play joins the league.
2. The organiser picks **Round robin** or **Knockout** and presses **Start tournament**. Sign-up closes,
   and every player is told in the chat whom they play.
3. The two players of a pairing sit down at **any** linked board and play. It does not matter who has
   White, or which pairing is played first. The result goes into the table the moment the game ends, and
   in a knockout the next opponents are announced as soon as they are known.
4. When the last game is over the winner is announced, and the leaderboard shows the final table until the
   organiser presses **Open new sign-up**.

The **Games** tab lists every pairing, round by round, and the leaderboard screen itself tells you what you
still have to play. Games between members that are not one of the tournament's pairings still count for
the ratings.

What the organiser can do (the organiser is whoever created the league; server operators can manage every
league):

| On the tab | |
|---|---|
| Standings | Select a player and **Remove player**. |
| Games | Select a game that is still to be played and enter its result by hand - for a no-show, or a game played elsewhere. Ratings do not change. |
| Boards | Every board within 32 blocks. Select one to **Link** or **Unlink** it. |
| Manage | The kind of league; **Start**, **Cancel** or clear the tournament; a **clock** and a **kind of chess** (standard or Chess960) that every linked board then uses; rename; **Add player** (anybody who is online); **Reset ratings**; **Blank this board**; **Delete league**. |

Other things worth knowing:

- A player who leaves the league (or is removed) during a tournament loses the games they still had to
  play. Nobody can join while a tournament is running.
- If the league sets the clock or the kind of chess, the buttons for them in the lobby of a linked board
  are locked. With Chess960, Shuffle still works.
- A board belongs to one league at a time. Breaking and replacing a board near the leaderboard links it again.
- Leagues are saved with the world. A world holds up to 64 leagues of up to 64 players each.

![A knockout on the wall](screenshots/knockout.png)

## The showcase world: MChess Arena

`showcase/MChess Arena` is a ready-made creative world that shows what a tournament can look like: a building
of two rooms, with a knockout in it that has reached its final.

![The hall, as you come in](screenshots/arena.png)

To open it, copy the folder `showcase/MChess Arena` into the `saves` folder of your Minecraft
(`%APPDATA%\.minecraft\saves`) and pick it from the Singleplayer list. Like any world with chess boards in
it, it needs this mod and Fabric API. Commands are allowed in it, and "Open to LAN" lets
friends in; they arrive where you do, just inside the doors.

**The hall** is where the early rounds are played:

- A **glass roof** on white ribs, so the hall is in daylight; three chandeliers hang from it.
- **Six tables** on the wooden playing floor, each a Chess Board on a block with a Chess Chair on either side.
- **Two screens** at the far end, between the two staircases, under a golden crown. The lower one is 21
  Leaderboards, seven wide and three high, showing the league "Arena Open": the table on the left, the
  pairings and the latest results on the right. The tall one above it is a Chess Display of 63 blocks that
  shows **the final, live**, while it is played next door in the theatre.
- **Seats along both walls** for whoever wants to watch. A chair that belongs to no board is a plain seat:
  right-click one to sit down.

![The two screens of the hall: the final, and the league](screenshots/arena_screens.png)

![The hall from the top of the stairs](screenshots/arena_hall.png)

**The theatre**, up either staircase, is where the final is played:

- **200 seats** in eight rows, each row a step higher than the one in front, with two carpeted aisles in
  line with the doors.
- **The stage**: a Large Chess Board on a white platform, the two players in profile, the prize on one side
  and the arbiter's desk on the other.
- **Three screens in golden frames** behind the players. In the middle the game itself, on a Chess Display
  five blocks wide and six high, with the names of the finalists above and below the board: it can be read
  from the last row. On either side of it a Leaderboard with the table of the league.

![The theatre from the back row](screenshots/arena_theatre.png)

**The light** is part of it. The hall has the sky above it by day; for the night there are the chandeliers,
a lantern on every pilaster, standing lamps along the playing floor and lamps hidden under the red carpet.
The theatre has no windows: lanterns on the walls, lamps in the ceiling and under the carpet of the aisles
keep the house dim, while the stage is as bright as day, behind a row of candles for footlights and under
two bars of spotlights. (What actually lights the stage are a few invisible Light blocks above it - hold
one, from `/give @s light`, and you can see them.)

**The tournament** is a knockout between eight stand-in players. The quarter-finals and semi-finals are
over - one quarter-final only after a drawn game that had to be played again - and the final is on the
stage, in front of an audience. In the hall the six who are out are still playing: three tables are busy,
three are free.

The players, the arbiter, the steward and the audience are mannequins (an ordinary Minecraft entity),
83 of them, who sit on the chairs the way players do. They wear the game's built-in skins, and they never
move a piece: their games stand still, without a clock. Time stands still too - it is always noon, the
weather does not change, and no mobs spawn.

Things to try: right-click a free board in the hall and you are sat down at it (put the computer on the
other side, or bring a friend); right-click a leaderboard to see the league; walk up the stairs and take a
seat in the theatre; right-click the Chess Display behind the stage and put one of the games from the hall
on it instead (every board of the building is in its list).

![The final](screenshots/arena_stage.png)

To make the building your own:

1. `/kill @e[type=minecraft:mannequin]` empties the chairs.
2. Open each board that has a game on it (three in the hall, one on the stage) and press **Abort**. Nobody
   who plays there is online, so anybody may clear it. The seats still carry the stand-ins' names; click
   one to take it over. The two Chess Displays stay connected to the board on the stage, and show whatever
   is played on it next.
3. Right-click a leaderboard and open **Manage**: **Cancel tournament**, then remove the stand-ins on the
   Standings tab. The league, all three leaderboards and all seven boards stay as they are; your players
   join at a leaderboard, and **Start** makes the pairings.

If you would rather begin with a league of your own, **Delete league** (twice) on the leaderboard of the
hall, type a name on the blank screen and press **Create league**. The boards within 16 blocks link
themselves; link the others on the **Boards** tab, which lists every board within 32 blocks - from the
leaderboard of the hall that is all seven. The two leaderboards in the theatre are blank now: right-click
each of them and pick the new league to show it there too.

![From outside](screenshots/arena_outside.png)

The world is built by the project itself (see [Building from source](#building-from-source)), so it can be
built again, or changed, whenever you like.

## Adding your own themes

Everything is data-driven, so a normal resource pack can add to it. Use your own namespace.

**Board theme** - `assets/<namespace>/board_themes/<name>.json`

```json
{
	"name": "My Theme",
	"order": 500,
	"light": { "color": "#F0D9B5" },
	"dark": { "color": "#B58863", "texture": "minecraft:textures/block/spruce_planks.png" },
	"frame": "#3B2A1A"
}
```

`texture` is optional and may point at any square texture (it is drawn once per square). Always give a `color` too:
without a texture it is the fill, with one it should be close to the texture's average colour (it is used for the coordinate labels).
Optional extra colours: `last_move`, `selected`, `check`, `dots`, `coord_light`, `coord_dark`
(`#RRGGBB` or `#AARRGGBB`).

**Piece set** - `assets/<namespace>/piece_sets/<name>.json`

```json
{
	"name": "My Pieces",
	"order": 500,
	"author": "Me",
	"license": "CC0",
	"atlases": [
		{ "size": 32, "texture": "mynamespace:textures/pieces/mine_32.png" }
	]
}
```

An atlas is 6 columns by 2 rows of `size` x `size` cells: king, queen, rook, bishop, knight, pawn;
white in the top row, black in the bottom row. Several sizes can be listed and the best fit is chosen.

**Sound theme** - `assets/<namespace>/sound_themes/<name>.json` maps `move`, `capture`, `check`,
`game_start`, `game_end`, `victory`, `defeat`, `draw` and `low_time` to sound events from your `sounds.json`.

## Building from source

The project keeps everything (Gradle home, caches, scratch files) inside this folder.
Gradle must run on Java 25; the code itself targets Java 21. The Minecraft launcher ships both.

```powershell
$env:JAVA_HOME = "<path to a Java 25 runtime>"; $env:GRADLE_USER_HOME = "$PWD\.gradle-home"; .\gradlew.bat build
```

No JDK installed? The Minecraft launcher's own Java 25 works: it is the folder named `java-runtime-epsilon`
(the one that contains `bin\java.exe`) inside the launcher's `runtime` directory.

- `gradlew build` - the mod jar ends up in `build/libs/`.
- `gradlew runClient` - start a development client.
- `gradlew runClientGameTest` - automated test: starts a real client, plays games with simulated mouse
  input (also on both Chess Board blocks in a world, through a league with two tournaments, at a table with
  chairs, on Chess Displays of every shape, and against a real dedicated server) and writes screenshots to
  `build/run/clientGameTest/screenshots/`.
- `gradlew runClientGameTest` with the environment variable `MCHESS_TEST_ONLY=arena` - builds the showcase
  world instead of testing (`src/gametest/java/dev/mchess/test/ArenaWorld.java`) and leaves it in
  `build/run/clientGameTest/saves/MChess Arena`. Copy it out before the next run: that folder is emptied
  every time. With `MCHESS_TEST_ONLY=arena-check` the copy in `showcase/MChess Arena` is opened in the
  test client and checked instead: the league, the screens, the boards, the games and everybody on a chair.
- `tools/EngineSelfTest.java` - move-generator (perft) and rules tests for the chess engine.
- `tools/TableSelfTest.java` - tests for the shared table: seats, ready, clocks, draw offers, the
  computer seat, saving. Needs no Minecraft.
- `tools/LeagueSelfTest.java` - tests for leagues: ratings, round robin, knockout with byes and replays,
  withdrawals, saving. Needs no Minecraft.
- `tools/ReviewSelfTest.java` - tests for the chess book: plays through short games and checks which moves the
  engine marks as blunders, and how scores and mates are written.
- `tools/MakeChessBookTexture.java` - draws the Chess Book item.
- `tools/MakeLeaderboardTextures.java` - draws the sixteen fronts of the Leaderboard block (one for every
  combination of neighbours).
- `tools/MakeChessDisplayTextures.java` - the same for the Chess Display.
- `tools/PixelizePieces.java` - converts SVG piece sets to pixel-art atlases.
- `tools/PiecePreview.java` - draws the 3D pieces of the board blocks without starting Minecraft (from a chair,
  from a third-person camera and close up), for working on their shapes.
- `tools/MakeLargeBoardTextures.java` - draws the top of the Large Chess Board and cuts it into its nine tiles.

## Credits and licence

AGPL-3.0-or-later, see [`LICENSE`](../LICENSE). Piece artwork and sounds come from [Lichess](https://github.com/lichess-org/lila)
and keep their own licences - see [`CREDITS.md`](../CREDITS.md).
