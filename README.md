# Duels

Ranked solo and team duels for Paper 1.21.11 and Java 21. Created by FightyFinn.

[**Download Duels.jar (1.7.1)**](https://github.com/FightyArchive/DuelsPlugin/raw/refs/heads/main/downloads/Duels.jar) · Paper 1.21.11 · Java 21

## Build

Use JDK 21 or newer and Maven 3.9 or newer. Download [HanneZHD ClanSystem 1.0.1](https://www.hannezhd.de/plugin.html?id=clansystem) and place the original file at `lib/ClanSystem-1.0.1.jar`. Maven needs it to compile and test the optional integration. Git ignores the file.

Run `mvn package` from the repository root. This runs the queue and clan integration tests and produces `target/Duels.jar`.

## Server setup

1. Stop Paper. Put `Duels.jar` in `plugins/`. Remove any older standalone Duels JAR. Avoid running another plugin that registers the same duel or team commands.
2. Optionally install ClanSystem 1.0.1. Start Paper and check the log for the selected team provider. Set `use-clansystem: false` in `plugins/Duels/config.yml` to use built-in teams even when ClanSystem is installed.
3. Give arena staff the permission `duel.setup`. Run `/area wand`, select two opposite corners including the full height and run `/area save`.
4. Stand at each starting point inside the arena and run `/duel setspawn 1` and `/duel setspawn 2`.
5. Test with two players in Survival. Both can click **1v1 Solo** in `/duel`. Players use their own gear. One match can run at a time.

## Playing

| Command | Action |
| --- | --- |
| `/duel` | Open the menu and review challenges |
| `/duel queue` | Join ranked solo matchmaking |
| `/duel leave` | Leave the queue or forfeit an active match |
| `/duel solo <player>` | Challenge a specific player |
| `/duel team <captain>` | Challenge another team |
| `/duel ready` | Mark yourself ready for a team match |
| `/duel accept` or `/duel decline` | Respond to a challenge |
| `/duel top` or `/duel top team` | View the rankings |
| `/team` | Open the team or clan menu |

With ClanSystem, each owner brings the online clan members who have marked themselves ready. Both sides need the same number of players, at least two per side including the owner. Built-in teams require their full roster. Clan and built-in team Elo are stored separately.

Back up `plugins/Duels/players.yml` and `plugins/Duels/config.yml` before updating. The automated tests cover matchmaking and clan membership. Verify live teleports, damage and inventory menus on a test server.
