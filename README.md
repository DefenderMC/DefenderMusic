# DefenderMusic 🎵

**Boomboxes, music players and headphones that play your own MP3s, through Simple Voice Chat.**

![A boombox playing music](docs/boombox.gif)

<sub>Pictures are drawn from the plugin's own models, not taken in the game.</sub>

**New here?** [Install it](#install), then follow [the guide](#the-guide). It explains every item and every button.

## What it can do

- **Boombox**: place it, and everyone near it hears the music. The range goes from 8 to 80 blocks
- **Music player**: right-click it, and only you hear the music. Others see headphones on you
- **A real screen**: play, next, back, shuffle, repeat, volume, bass and range
- **Song library**: songs for everybody, and up to 10 of your own

## Install

1. Install [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) on the server. **Players need its mod in their game to hear the music.**
2. Download the jar from [Releases](https://github.com/DefenderMC/DefenderMusic/releases) and put it into the `plugins` folder of your Paper server.
3. Set [DefenderPack](https://github.com/DefenderMC/DefenderPack) as the server's resource pack. [Here is how](https://github.com/DefenderMC/DefenderPack#how-to-install-it). Without it the items and screens look broken.
4. Restart.

Optional: **PacketEvents**. It hides the player's own items while a screen is open.

## The guide

1. [Put songs on the server](#1-put-songs-on-the-server)
2. [Boombox: music for everybody](#2-boombox-music-for-everybody)
3. [Music Player: music only for you](#3-music-player-music-only-for-you)
4. [The buttons](#4-the-buttons)
5. [It does not work?](#it-does-not-work)

### 1. Put songs on the server

There is no music in this plugin, so an admin adds some first.

1. Rename your MP3 files. **Only letters, numbers, `_` and `-` work**, so `Party_mix.mp3` is fine and `Party mix.mp3` is not. In the game `_` is shown as a space.
2. Put them into `plugins/DefenderMusic/songs/shared`.
3. Type `/song reload`.

A song for one player: send the MP3 as a file in Discord, copy its link and type `/song add <player> <name> <link>`. Other links don't work. Each player can have 10 songs, and everybody can play them.

### 2. Boombox: music for everybody

<img src="docs/recipes/boombox.png" width="400" alt="Boombox: 3 iron ingots, note block, jukebox, note block, iron ingot, redstone, iron ingot">

1. Craft it and place it like a block.
2. **Right-click** it and press **SONG LIBRARY**.
3. Click a song. Everybody near the boombox hears it.
4. **Punch it** to pick it up.

### 3. Music Player: music only for you

<img src="docs/recipes/musicplayer.png" width="400" alt="Music Player: iron ingot, glass, iron ingot, iron ingot, redstone, iron ingot, iron ingot, note block, iron ingot">

1. Craft it and hold it in your hand.
2. **Right-click**, press **SONG LIBRARY** and click a song.
3. Now you can put it away. The music goes on as long as the player is in your inventory.

While you listen, others see headphones on your head. Your helmet stays on.

![A player with headphones](docs/headphones.png)

### 4. The buttons

![The boombox screen and the song library](docs/screen.png)

| Button | What it does |
|---|---|
| The three at the top | Back, play or pause, next |
| SHUFFLE | Plays the songs in a mixed order |
| REPEAT | Plays the same song again |
| SONG LIBRARY | All songs. `<` and `>` turn the page |
| VOL and BASS | Louder or quieter, more or less bass |
| RANGE | How far the boombox is heard, from 8 to 80 blocks. The music player does not have it |

### It does not work?

| Problem | Answer |
|---|---|
| I hear nothing | You need the mod Simple Voice Chat in your own game. Check that it is connected |
| My song is not in the list | Look at the file name, see part 1. Then type `/song reload` |
| "Too many playing" | At most 12 players and boomboxes play at the same time |
| "Server is busy" | The server is slow at the moment. Try again later |

## Commands

| Command | What it does | Permission |
|---|---|---|
| `/song [list]` | The songs | everyone |
| `/song remove <name>` | Removes one of your songs | everyone |
| `/song add <player> <name> <link>` | Adds a song for a player, from the link of a file in Discord | `defender.songs` |
| `/song reload` | Looks for new files | `defender.songs` |
| `/boombox [player]` | Gives a boombox | `defender.music` |
| `/musicplayer [player]` | Gives a music player | `defender.music` |
| `/recipes` | The recipes of all Defender plugins | everyone |

OPs have both permissions.

## Build it yourself

You need Java 21 or newer and Maven.

```
mvn package
```

The jar is then `target/DefenderMusic-2.4.0.jar`.

## Good to know

- A song can have 10 MB and 10 minutes. There is room for 200 shared songs, and at most 12 players and boomboxes play at the same time.
- **Some texts in the game say "/song in Discord".** On our server a Discord bot lets players add their own songs. That bot is not part of this plugin. Without it an admin adds the songs.
- Only add music that you may use.
- The inner names `stalin:` and `stalinradio` are from the first version. Items that players already own depend on them, so they stay.
- If the server used the plugin under its old name, StalinMusic, its folder is copied over at the first start.

## About

Made by Defender_XD1 for our own SMP, with a lot of help from AI. Tested on Paper 26.3.

## Licence

[GPL-3.0](LICENSE). It uses the API of PacketEvents (GPL-3.0) and of Simple Voice Chat. The MP3 reader in the jar is JLayer (LGPL 2.1), see [THIRD-PARTY.md](THIRD-PARTY.md).
