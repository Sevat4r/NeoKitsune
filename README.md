# Neo Kitsune: Quick Guide

Neo Kitsune adds a kitsune companion who follows you, fights at your side, remembers how you treat her and talks back through a language model.

## Getting started
- The first time you join a world you get a **Kitsune Soul Gem** with your own Kitsune inside. Right-click the ground to release her.
- A Kitsune that nobody owns becomes yours the first time you right-click her.

## Talking to her
- Press **B** (you can rebind it under *Neo Kitsune* in Controls), type a message and press Enter. Any of your Kitsune within 16 blocks will hear you.
- She answers as a whisper in chat. You can also tell her what to do in plain words, like "follow me" or "wait here". This only works if the server has an `intentModel` set.
- Her mood can also react to the emotion in your messages. With an `emotionModel` configured, she can recognize affection, playfulness, anger and frustration directed at her. Ordinary conversation and frustration about unrelated game events do not count.
- For roleplay actions, start your message with **`!`** (for example, `!hugs Aoi` or `!gives her a flower`). This tells her you are *doing* something rather than saying it. The named Kitsune reacts in character; if you do not name one, the nearest companion reacts. Roleplay actions are just for storytelling: they do not perform game actions, give items, issue orders or change mood.
- Chat needs an OpenAI-compatible endpoint, such as LM Studio running locally. See **Config** below.

## Taking care of her
| Action | How |
|---|---|
| Open her inventory | **Shift + right-click** her |
| Heal her | Right-click her with food while she's hurt |
| Give orders | Use the **Follow / Stay / Stop** buttons in her inventory, or tell her in chat |
| Give a gift | Put an item in the **Gift** slot of her inventory and press **Give** |
| Show/hide her armor | Toggle it in her inventory |

**Gifts:** each Kitsune has favorites and things she hates. Food and trinkets get used up, and equipment she likes, she'll wear. If you take a gift back without giving her something in its place, she'll be upset.

## Mood
Her mood goes **Hostile → Cold → Neutral → Warm → Devoted**. You can see it in her inventory.
- **Raises it:** gifts she likes, feeding her, and spending time near her.
- **Lowers it:** hitting her, gifts she dislikes, and taking gifts back.
- When she's **Cold** she may refuse orders, and when she's **Hostile** she won't take any.

## Soul Gem
- Craft one from 8 gold nuggets around a diamond.
- Right-click your Kitsune to store her in it. All her items, her mood and her memory go with her. Right-click the ground to let her out.
- A gem belongs to the first Kitsune you put in it and only works for her after that.

## If she dies: Spirit Ofuda
- An owned Kitsune that dies drops a glowing **Spirit Ofuda** with **everything she had**, items and armor included. Nothing else drops. She'll whisper to you where it is.
- The ofuda can't be destroyed by fire, explosions or despawning. If it falls into the void, it's gone.
- To bring her back, right-click a **lit soul campfire** with the ofuda. It costs **5 XP levels** by default and is free in creative. Only her owner can do this.

## Custom companions (packs)
- Packs go in `config/neokitsune/packs/<id>/`. Each pack has an `info.json` (name, skin, arms, scale), a `skin.png`, a `prompt.txt` (her personality) and a `gifts.json` (her likes and dislikes). Use the built-in default pack as a template.
- A Kitsune uses the pack whose id matches her name. To give her a pack, rename her with a name tag, e.g. "Aoi" loads the pack `aoi`.
- Packs are sent to players when they join the server.

## Config
These settings are in `config/neokitsune-common.toml`, or in game under Mods → Neo Kitsune → Config.
- `apiUrl`, `model`, `apiKey`: the chat endpoint. The default points to LM Studio at `127.0.0.1:1234`.
- `intentModel`: the model that turns chat into orders. Leave it empty to turn this off.
- `emotionModel`: the model that classifies the emotion in your messages and lets her react through relationship mood. Leave it empty to turn this off. It uses the same API URL and key as chat and intent detection.
- `chatRange`, `maxHistoryMessages`, `maxReplyChars`, `temperature`, `maxTokens`, `timeoutSeconds`
- `resurrectLevels`: how many XP levels the Spirit Ofuda costs.

## Commands (operators)
- `/neokitsune reload packs`: reloads packs and sends them to everyone online.
- `/neokitsune reload intent`: tests the intent model.
- `/neokitsune reload emotion`: tests the emotion model.
- `/neokitsune reload`: reloads packs and tests both configured classifiers.
- Creative tab **Neo Kitsune** has debug items to raise, lower, reset or inspect a Kitsune's mood.

