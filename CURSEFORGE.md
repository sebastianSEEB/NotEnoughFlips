Not Enough Flips is a trading helper for Hypixel SkyBlock. It prices every item you hover over, finds auction, bazaar and craft flips, and tells you when something is listed far below what it's worth. It only shows you information. It never buys, bids or clicks for you.

I went from 1M to 100M coins in two days with this mod and no money-making guides. How you do depends on how much you play, what you start with and what the market is doing. Flips can also lose money, so every flip shows how sure the mod is about it.

Works on Minecraft **26.3, 26.2, 26.1.x and 1.21.11** with Fabric. Needs Fabric API.

## Quick tour

- **Prices in every tooltip:** a fair value, the lowest BIN, the 7-day trend and a verdict (GOOD BUY, FAIR PRICE or OVERPRICED).
- **FLIP panel:** auction, bazaar and craft flips ranked for your budget, a list of everything snipeable, and your profit per hour.
- **Snipe alerts:** a banner the moment a BIN is listed far under value, with a countdown to when Hypixel lets you buy it.
- **Craft flips from your own recipes:** what you can craft for profit right now, counting what you already have in your inventory and sacks.
- **Dungeons:** reward chests valued against their cost, with the best one outlined, and a minimap of your dungeon map.
- **SkyBlock helpers:** Experimentation Table highlights, Fairy Soul markers, and an events calendar with seasonal buy and sell prompts.
- **Safety checks:** a warning on the button before you buy a fake item or an overpriced BIN, list at a typo price or fall for a bazaar price trap.

## Prices

Hover over an item to see its fair price, the lowest BIN, the 7-day trend and a verdict. An item is only compared with identical copies, meaning the same stars, recombobulator, hot potato books, big enchants, gems, attributes, skin and scrolls. If its sales are too spread out to price, the tooltip says NO RELIABLE PRICE instead of guessing.

Sales that look manipulated, such as sudden pumps or buyouts, are left out of the price and marked red on the chart. An upgraded item is never valued above the cheapest listed copy with the same or better upgrades, and never below what an NPC pays for it. Upgrades buyers don't pay extra for, like enchants anyone can add at the enchanting table, aren't counted.

## Flipping

Press E and click FLIP, to the right of your inventory. Scroll its lists with the mouse wheel. The panel has five tabs:

- **AH:** auction flips, priced at what the item really sells for rather than at one lucky sale.
- **Bazaar:** live order flips. Profit per hour counts how often your order would be outbid, so a product where you'd lose the top spot every few seconds doesn't look like easy money. The Spread sort uses the formula other bazaar tools use, and each row says whether NEF's stricter list agrees. The Essence sort ranks every essence by what it makes an hour, best first.
- **Craft:** recipes that sell for more than the ingredients cost (more below).
- **Snipe:** everything that can be sniped right now.
- **Profit:** what you made this session (with profit per hour), today and this week, and every AH flip with what you paid, what you got after fees and how long you held it.

The **DEALS** button above your inventory lists every underpriced BIN from the mod's own auction scan, and NPC flips (items on the AH or bazaar that an NPC pays more for). Click a row to open it.

## Snipe alerts

When a BIN is listed far below the lowest BIN (50% by default), a banner appears at the top of your screen. It skips manipulated or erratic markets, low-value and slow-selling items, and items that are usually cheap anyway, like skins, dyes, runes and cakes.

Click the banner to open the auction. If the deal is profitable, the Buy button is highlighted. Pressing it is up to you. New BINs can't be bought for their first 20 seconds, so the mod counts down on Hypixel's own clock: tenths of a second on the Buy button, and three ticks and a GO you can hear. You click on the GO instead of reacting to it.

Two kinds of alert cover deals most snipe macros miss. Upgrade snipes catch copies priced like a plain one but carrying stars, a recomb, gems or big enchants. Ending-auction alerts point out regular auctions about to end well under value, with the most you can bid and still profit.

## Craft flips for your recipes

The Craft tab works out every minute which crafts sell for more than their ingredients cost, using live bazaar, NPC and auction prices. With your API key it reads your collections, slayer levels and Heart of the Mountain and only shows recipes you've unlocked. It also learns your recipes when you browse SkyBlock's Recipe Book. If a craft you can't make still shows up, open it and click "I don't have this recipe".

Click a craft for the shopping list, and click an ingredient to go and buy it. The mod counts what you already have (inventory and sacks, plus ender chest and backpacks with Hypixel's Inventory API setting on) and shows how many of each ingredient you still need. The "my stuff" view lists crafts you can make right now from your own materials that sell for more than the materials would.

## Selling and trading

- **Undercut alerts:** a chat alert with a link when someone lists a copy with the same or better upgrades for less than your BIN, usually within seconds.
- **Suggested BIN price:** in Create BIN Auction, the mod shows what to list at and fills it into the price sign when you click the price button. You check it and press Done.
- **Trade check:** in a player trade, a panel shows what you give and what you get are worth.
- **Bidder check:** in an auction, a panel shows how many coins each other bidder has. If none of them can go much higher, you don't need to open with a big bid.
- **Bazaar orders HUD:** press O to see your buy orders and sell offers in the top right while you play, each marked as on top, outbid or filled.
- **Price alerts:** `/nef alert under 600m hyperion` or `/nef alert over 3m booster cookie`. You get a chat message and a ping when the price crosses your line.

## Seasonal prices and events

Some prices follow the SkyBlock calendar: candy around the Spooky Festival, gifts around the Season of Jerry, and so on. The Seasons view (`/nef season`) lays every year of a product's price history over one SkyBlock year with the events marked. A pattern only counts as tradeable if buying in its cheap window and selling in its expensive one made money in years it wasn't picked from.

The **EVENTS** button above your inventory shows the events coming up with countdowns, and BUY NOW or SELL NOW for seasonal products that are in their window. You get one chat line when a window opens. The list grows as more price history comes in.

## Dungeons

In a run's chest menu, in Croesus or the reward room, every chest is valued against what it costs to open. The best one is outlined in gold, and the runner-up in aqua when it's still worth it after a Dungeon Chest Key. A panel lists each chest's worth, cost and profit, and inside a chest the title row shows its value minus its cost.

The Magical Map from your hotbar is drawn as a minimap in the top-left corner. You're a green arrow that turns with your camera, and teammates are blue dots. It shows only what that map shows.

## Experimentation Table

Chronomatron and Ultrasequencer remember the pattern for you and outline the next square in green and the one after in yellow. Superpairs remembers every tile you've turned over and numbers the matching pairs. It only highlights. You do the clicking.

## Fairy Souls

Every Fairy Soul on your island gets a marker, visible through walls, with its distance. The nearest one is labelled and tells you which way to turn when it's behind you. Click a soul and its marker disappears. Your inventory shows your count out of all 271 in the bottom-right corner, along with markers left on the island and exchanges waiting at Tia.

## Trade Desk

`/nef desk` opens an overview of your trading in a Minecraft-style menu:

- **Home:** your cash, coins on the AH, coins to collect, today's profit, a to-do list and what ends next.
- **My Auctions and Bids:** everything you have listed or bid on, with what each item is worth.
- **Bought:** everything you bought from a suggestion and still hold, with what you paid, the goal price and how close it is.
- **Coins:** what your coins add up to once everything settles, and how that changed over the last week.
- **Bazaar:** 7-day charts, signals for products that drifted out of line with the ones they usually move with, and 1, 6 and 24-hour forecasts.
- **Settings:** every option in one place.

## Safety checks

Before a common trap costs you coins, the mod puts a red box and a short reason on the button:

- **Fake items:** the name says one thing but the SkyBlock id is another.
- **Overpriced BINs:** the price is 30% or more above what that exact copy is worth.
- **Your own typos:** in Create BIN Auction, a price 20% or more under the lowest BIN is marked red.
- **Bazaar traps:** Sell Instantly pays far under the 7-day normal (a flash-crash buy order), or Buy Instantly costs far over it (a pump).
- **Fees:** the AH listing fee and claim tax, and your own bazaar tax (`/nef bztax 1.125` after the Bazaar Flipper upgrade).

## Getting started

1. Install Fabric Loader and Fabric API.
2. Put the jar for your Minecraft version in your `mods` folder. Only one Not Enough Flips jar at a time.
3. Join SkyBlock, press E, click FLIP and answer three questions: your budget per flip, how much risk you accept and how long you'll wait for a sale.

A free Hypixel API key from developer.hypixel.net turns on the bidder check, your recipe unlocks, your Fairy Soul count and your bank balance in the Trade Desk. Add it with `/nef apikey <key>`. It's saved only in your own config file.

## Commands

| Command | What it does |
|---|---|
| `/nef <item>` | Price card for an item, or the one in your hand |
| `/nef desk` | Open the Trade Desk |
| `/nef settings` | Every option in one place |
| `/nef flips` · `/nef bzflips` | Best auction and bazaar flips for your budget |
| `/nef snipe` | Snipe settings: `on`/`off`, `min 50`, `max 20m`, `block <ID>` |
| `/nef alert under\|over <price> <item>` | Price alerts (`list`, `remove <n>`, `clear`) |
| `/nef ending on\|off` | Alerts for regular auctions ending under value |
| `/nef season` | Seasonal price charts |
| `/nef souls` | Fairy Soul markers: `on`/`off`, `reset`, `allfound` |
| `/nef orders` | Bazaar orders HUD (also key O): `size small\|medium\|large`, `max <1-20>` |
| `/nef session` | Profit this session and per hour |
| `/nef minvalue <amount>` | Ignore items worth less than this (1M by default) |
| `/nef bztax <percent>` | Your bazaar tax (1.25 by default) |
| `/nef mode simple\|pro` | Short or detailed tooltips |
| `/nef apikey <key\|clear>` | Your Hypixel API key |

## FAQ

**Does it buy things for me?**
No. It never sends purchases, bids or clicks. The most it does is open an auction page or fill in a bazaar search, and you press every button.

**Can I get banned for using it?**
The risk is low, but nobody can promise it's zero. Hypixel's rules say every mod is used at your own risk, and that a mod which doesn't clearly fit an allowed category should be treated as not allowed. Not Enough Flips never buys, bids, clicks or confirms anything and doesn't change what your game sends to the server. Its prices come from public APIs, so it has no hidden view of the auction house. The one setting that sends a command without a click is the sniper's "Open by itself" option. It's off by default. Leave it off for the lowest risk, and check Hypixel's Allowed Modifications page now and then, since the rules can change.

**Where does the data come from?**
The public Hypixel API, SkyCofl price history and an open data site rebuilt every hour from those APIs. Everything else is worked out on your own PC. Your trades, profit and settings stay in your `.minecraft/config` folder, and nothing about you is sent anywhere.

**Why does an item say NO RELIABLE PRICE?**
Its recent sales are spread so widely that any average would mislead you, usually because the copies had very different upgrades or the sales were coin transfers, and no copy with the same upgrades is listed to compare with.

**Why are the forecasts or seasonal patterns empty?**
Forecasts need about 12 hours of price history and seasonal patterns need several SkyBlock years. They fill in on their own.

---

<sub>Open source under MIT with credit: [GitHub](https://github.com/sebastianSEEB/NotEnoughFlips) · [Discord](https://discord.gg/RMK8cHmWUD) · [Report a bug](https://github.com/sebastianSEEB/NotEnoughFlips/issues) · Not affiliated with Hypixel, Mojang or Microsoft.</sub>
