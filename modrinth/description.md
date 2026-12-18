Plan any potion and get walked through it at the brewing stand, without leaving the game.

Which ingredient goes in first? Was it redstone or glowstone? Brew Planner shows the whole chain of brews for any potion, counts everything you need for as many bottles as you want, and then guides you at the brewing stand.

## Plan it

Press **N** to open the planner.

- Pick any potion: drinkable, splash or lingering. Type to search.
- See every step: which reagent goes in, and what each brew turns into.
- Choose how many bottles (three per batch) and get the full shopping list: bottles, every reagent and the blaze powder to fuel it, with what you have and what you're missing.
- Already carrying Awkward Potions or a potion halfway there? It starts from those instead of water.

## Brew it at the stand

Open a brewing stand and a guide panel appears beside it:

- It tells you what goes in next: bottles, fuel or the next reagent, and outlines the stacks to use in your inventory.
- It reads the bottles in the stand to see how far along they are, so it always knows the next step, even if you walk away halfway.
- Counts batches when you take finished potions out.
- No plan yet? One click brews the potion you last picked in the planner.

## Let it do the work (optional)

Turn on **Automation** in the settings and Brew Planner can do the clicking for you:

- **Check nearby chests:** looks in the chests, barrels and shulker boxes within reach and counts what's in them.
- **Do it for me:** takes what's missing out of the chests, opens the brewing stand, adds bottles, fuel and every reagent, runs every batch, and takes the potions out.
- **Chest roles:** open a chest and mark what it's for: *Ingredients*, *Bottles*, *Fuel* or *Finished potions*. Once a chest is marked for something, automation only takes that from marked chests and leaves your other chests alone. Finished potions go into the potions chest. Marked chests get a pink-purple outline and a tag like "Brewing: Ingredients" so you can see them at a glance.
- Stops safely when something's off (missing ingredients, a full inventory, a stand that won't start). Press **N** or click **Stop** to stop it yourself.
- It never walks on its own: everything has to be within arm's reach.
- Plays nicely with our other mods (Anvil Order, Villager Trade Finder): only one of them automates at a time.

Automation is **off by default**. Some servers don't allow mods that click for you, so check the rules before turning it on there.

## Good to know

- Client-side only. Works on any server, including vanilla ones.
- In singleplayer it reads the world's own brewing recipes, so data packs and modded potions just work. Servers don't send their brewing recipes to players, so on a server it uses the vanilla recipes.
- Settings for the guide (on or off, which side, highlights), default bottle count, click sounds and automation. Open them from the planner or from Mod Menu.
- Requires Fabric API. Mod Menu is optional.

Source code and issue tracker: [GitHub](https://github.com/PizzaSpark/brew-planner). Licensed under MIT.
