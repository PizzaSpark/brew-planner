<img src="src/main/resources/assets/brew-planner/icon.png" width="128" align="right" alt="Brew Planner icon">

# Brew Planner

Plan any potion and get walked through it at the brewing stand, without leaving the game.

A client-side Fabric mod for Minecraft Java Edition **26.4.1**.

## Features

- **Planner (press `N`)**
  - Pick any potion (drinkable, splash, lingering, ...) or type to search.
  - See the chain of brews: which reagent goes in at each step and what it turns into.
  - Pick how many bottles; get the full list of what it takes (start bottles, each reagent, fuel)
    with what you carry, what's in nearby chests and what's missing.
  - Starts from potions you already have (Awkward Potions, a potion halfway along) when that's shorter.
- **Brewing stand guide:** a panel beside the stand says what goes in next (bottles, fuel, the next
  reagent), outlines the stacks to use, and counts batches. It reads the bottles in the stand to know
  how far along they are, so it never gets out of step. No plan yet? One click brews the potion you
  last picked in the planner.
- **Works with data packs and modded potions:** in singleplayer everything is read from the world's
  own brewing recipes, never a hard-coded list. Servers don't send brewing recipes to players, so on
  a server the mod uses the vanilla recipes that ship with the game.
- **Settings** for the guide (on/off, side, highlights), default bottle count and click sounds.
  Open them from the planner, or from [Mod Menu](https://modrinth.com/mod/modmenu).

### Automation (optional, off by default)

Turn it on in the settings and the mod clicks for you. **Check nearby chests** counts what's in the
chests, barrels and shulker boxes within reach. **Do it for me** takes what's missing out of those
chests, opens the brewing stand, puts in bottles, fuel and each reagent, runs every batch and takes
the potions out. It stops on anything unexpected; press N or Stop to stop it. It never moves you.
Some servers don't allow automation, so check before using it there.

**Chest roles:** with automation on, a panel beside any open chest lets you mark it as an
*Ingredients*, *Bottles*, *Fuel* or *Finished potions* chest. Once a chest is marked for something,
automation only takes that kind of item from chests marked for it (any chest in reach when none
are), never takes from the potions chest, and stores finished potions there. Marks are saved per
world or server in `config/brew-planner-chests.json`. Marked chests within 24 blocks get a pink-purple outline and a tag
such as "Brewing: Ingredients".

If a potions chest is full, it moves on to the next one, or tells you there's no room.

If you also run our other mods (Anvil Order, Villager Trade Finder), only one of them automates at a time.

## Requirements

- Minecraft 26.4.1, Fabric Loader 0.20.1+, Fabric API
- Optional: Mod Menu (adds a Configure button)
- Client only: works on any server, including vanilla.

## How the planner works

Every brewing recipe is an edge from one potion to another with one reagent. Starting from the
water bottle (and any potions you carry), the planner runs a shortest-path search over that graph:
fewest brews first, and among equally short chains, the one using reagents you have.

## Building

Inside the `minecraft-mods` workspace (it provides Java 25 and Gradle's cache in `.tools`):

```
.\build.ps1                    # jar in build\libs
.\build.ps1 test               # planner unit tests
.\build.ps1 runClientGameTest  # opens the game, tests the planner, stand guide, automation and Mod Menu, saves screenshots
.\build.ps1 export             # release jar to <workspace>/exports/brew-planner/brew-planner-<version>+mc<minecraft>.jar
```

## Icon

Placeholder pixel art drawn by `art/make_icon.py`. To be replaced by a hand-drawn icon before the Modrinth release.

## License

[MIT](LICENSE)
