# MChess credits

MChess is free software, licensed under the GNU Affero General Public License, version 3 or later
(see `LICENSE`). The chess engine, the user interface, the blocks and their models, the Chess Book item and
its picture, and the tools in `tools/` were written for this mod. The piece artwork and the sounds come
from the Lichess project and keep their own licences, listed below.

Everything below was taken from the official Lichess repository
<https://github.com/lichess-org/lila> at commit `2f7b7f5124f15a0e5e16eb7ca52375be63c83009`.
The licence information is the one stated in that repository's `COPYING.md`.

## Piece sets

The SVG originals in `public/piece/<set>/` were converted to pixel-art atlases by `tools/PixelizePieces.java`
(render, downsample, hard-edge alpha, palette reduction, one-pixel outline). The shapes are the authors';
only the rendering is new. The atlases are in `assets/mchess/textures/pieces/`.

| In game   | Lichess set | Author                       | Licence           |
|-----------|-------------|------------------------------|-------------------|
| Classic   | cburnett    | Colin M.L. Burnett           | GPL-2.0-or-later  |
| Merida    | merida      | Armando Hernandez Marroquin  | GPL-2.0-or-later  |
| Chessnut  | chessnut    | Alexis Luengas               | Apache-2.0        |
| Bold      | mpchess     | Maxime Chupin                | GPL-3.0-or-later  |
| Fantasy   | fantasy     | Maurizio Monge               | MIT               |
| Celtic    | celtic      | Maurizio Monge               | MIT               |
| Spatial   | spatial     | Maurizio Monge               | MIT               |
| Pixel 16  | pixel       | therealqtpi                  | AGPL-3.0-or-later |

"Pixel 16" was already pixel art; it is used at its native 16x16 resolution without conversion.

## Sounds

Real recordings, copied byte for byte (only renamed) from `public/sound/sfx/` in the Lichess repository.
Nothing was synthesised or edited.

| Files in `assets/mchess/sounds/` | Lichess originals | Author | Licence |
|---|---|---|---|
| `sfx/*.ogg` | `sfx/{Move,Capture,Check,Victory,Defeat,Draw,GenericNotify,LowTime}.ogg` | [Enigmahack](https://github.com/Enigmahack) | AGPL-3.0-or-later |

The sounds you hear on the Lichess website by default (its "standard" set) are **not** part of this mod.
Lichess lists them as non-free, without an author or a licence, so nobody but Lichess may pass them on.
A resource pack can add any sounds you have the right to use: see "Adding your own themes" in the guide.

## Board textures

The block-style board themes (Woodland, Stone, Nether, ...) do not ship any textures. They point at
textures that are already part of Minecraft and are read from the game at run time.

## Licence notices

- **GPL-2.0-or-later, GPL-3.0-or-later, AGPL-3.0-or-later** (Classic, Merida, Bold, Pixel 16, the sounds):
  used here under the terms of the AGPL, version 3, whose full text is in `LICENSE`. The texts of the GPL are at
  <https://www.gnu.org/licenses/>.
- **Apache-2.0** (Chessnut): Copyright 2015 Alexis Luengas. Licensed under the Apache License, Version 2.0;
  a copy is at <https://www.apache.org/licenses/LICENSE-2.0>. The original is at
  <https://github.com/LexLuengas/chessnut-pieces>. Changes made here: redrawn as pixel art, as described above.
- **MIT** (Fantasy, Celtic, Spatial), from <https://github.com/maurimo/chess-art>:

  ```
  MIT License

  Copyright (c) Maurizio Monge

  Permission is hereby granted, free of charge, to any person obtaining a copy
  of this software and associated documentation files (the "Software"), to deal
  in the Software without restriction, including without limitation the rights
  to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
  copies of the Software, and to permit persons to whom the Software is
  furnished to do so, subject to the following conditions:

  The above copyright notice and this permission notice shall be included in all
  copies or substantial portions of the Software.

  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
  IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
  FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
  AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
  LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
  OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
  SOFTWARE.
  ```

## Build-time tools

- [Fabric Loader, Fabric API, Fabric Loom](https://fabricmc.net/) - Apache-2.0
- [JSVG](https://github.com/weisJ/jsvg) 2.2.0 (MIT) - used only by `tools/PixelizePieces.java` to render the SVGs;
  it is not part of the mod.
