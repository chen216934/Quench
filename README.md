# Quench · Sword Forging

> 中文读者可以直接跳到 **[中文说明](#中文说明)**（内容与英文完全一致）。
>
> A blacksmith / sword-forging minigame plugin for **Minecraft Paper 1.20.1**.
> Take an order → heat a blank → put it on an anvil → hammer it → roll traits → sell it to the customer.
> **No GUI at all** — everything happens through blocks, items and the drop key.

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0.html)
![Java](https://img.shields.io/badge/Java-17-orange)
![Paper](https://img.shields.io/badge/Paper-1.20.1-brightgreen)

**English** · [中文说明](#中文说明)

| Heat the blank | Onto the anvil | Quench in the trough |
|:---:|:---:|:---:|
| ![Heating a sword blank on the campfire](docs/images/1-heat.webp) | ![A forged sword lying flat on the anvil](docs/images/2-anvil.webp) | ![Quenching the sword in the water cauldron](docs/images/3-quench.webp) |

> *Quench* is just a common English word used here as the plugin's name. This project is not
> affiliated with, endorsed by, or connected to any other product, brand or trademark that also
> uses the name *Quench*.

---

## Table of contents

- [What is this](#what-is-this)
- [Gameplay](#gameplay)
- [Commands & permissions](#commands--permissions)
- [Installation](#installation)
- [Building from source](#building-from-source)
- [Configuration](#configuration)
- [Numbers & balance](#numbers--balance)
- [Compatibility](#compatibility)
- [Addon API](#addon-api)
- [Naming & IP](#naming--ip)
- [License](#license)
- [中文说明](#中文说明)

---

## What is this

A complete forging loop with zero GUI:

- `/forge` hands out a round: **1 anvil + 3 sword blanks + 1 hammer**;
- place the anvil → a **campfire** lights up next to it;
- right-click the campfire with a blank → it heats for 2 s and becomes a **glowing sword**;
- right-click an anvil with the glowing sword → the sword **lies flat** on the anvil;
- **left-click** the anvil with the hammer → the success rate drops with every hit, and
  enough successful hits **level the sword up** (Lv.0 → Lv.5);
- every level-up may roll a **trait** (8 of them: 5 positive, 3 negative) that modifies the price;
- press **Q** to sell the finished sword to a merchant, or to the **customer order** of that round
  (level + trait requirements, +20% payout when it matches);
- after all 3 swords are resolved the anvil and campfire disappear and a new round can start.

Design details that are deliberate:

- The success rate is **per sword** and stored in the item's PDC; it decays with every hammer hit.
- **Levelling up restores** the rate to that level's base value (restored, not refilled).
- "Zen" (入神) is a recurring protection window: every 6–8 unprotected hits it triggers and
  shields the next 4 hits from shattering.
- The sword is displayed on an armor stand and **rotates around its own centre**, so tuning the
  angle never flings it off the anvil.
- Hit feedback is shown as a **subtitle in the centre of the screen**; the chat is kept for big
  events only, so it does not cover the view.
- Every hit plays an **anvil strike sound** (the same one the enchanting table / anvil GUI uses).

> Swords, hammer and anvil are plain items with PDC tags. Holding a random stone sword does nothing.

## Gameplay

| Step | Action | Notes |
|---|---|---|
| 1 | `/forge` | Receive a round **and accept one customer order** |
| 2 | right-click the ground with the anvil | needs 5×3 free space, a campfire is placed automatically |
| 3 | right-click the campfire with a blank | 2 s later it becomes a *glowing sword* |
| 4 | right-click an anvil with the glowing sword | the sword lies flat on it (**the anvil GUI never opens**) |
| 5 | **left-click** the anvil with the hammer | 1 hit per second; action bar shows rate / damage / break / progress / zen |
| 6 | right-click the anvil **with an empty hand** | take the sword back (costs `collect-fine`, counts as a resolved sword) |
| 7 | **Q** while holding a forged sword | sell it to the customer or merchant |
| 8 | **F** while holding a forged sword | give up on a hopeless sword (costs `abandon-fine`) |
| 9 | right-click the campfire with a forged sword | **re-forge once** (levels and traits are kept) |

## Commands & permissions

| Command | Permission | Description |
|---|---|---|
| `/forge` | `quench.use` (default: everyone) | start a round / accept an order |
| `/forge cancel` | same | abandon the round (costs `cancel-fine`) |
| `/forge order` | same | show the current customer's requirements |
| `/forge help` | same | in-game help |
| `/forge reload` | `quench.admin` | reload `config.yml` |
| `/forge status` | `quench.admin` | core state + how many types / traits / blueprints are registered |
| `/forge activate` | `quench.admin` | self-test: wake a dormant core (`activation.required: true`) |
| `/forge tune <x\|y\|z\|yaw\|cx\|cz> <delta>` | `quench.admin` | nudge where the sword rests (saved to `display.yml`) |
| `/forge tune reset` | `quench.admin` | reset the display offsets |

Aliases: `/duanjian`, `/锻剑`.

## Installation

1. Server: **Paper 1.20.1** (`api-version: 1.20`), **Java 17**.
2. Drop `Quench-x.y.z.jar` into `plugins/`.
3. Start once to generate `plugins/Quench/config.yml`.
4. Apply changes with `/forge reload` (or restart).

The economy backend is a **scoreboard objective** (default: `money`), so no economy plugin is
required. To hook Vault or another currency, replace `balance()` / `setBalance()` in
`QuenchPlugin`.

> Note: in-game text is currently **in Chinese**. The messages are plain string literals in the
> source; PRs translating them (or moving them to a language file) are welcome.

## Building from source

```bash
mvn clean package
# output: target/Quench-1.2.0.jar
```

The only dependency is `io.papermc.paper:paper-api:1.20.1-R0.1-SNAPSHOT` (`provided`);
nothing needs to be shaded.

Without Maven, as long as `paper-api` is on the classpath:

```bash
javac --release 17 -encoding UTF-8 -cp paper-api.jar -d classes $(find src -name '*.java')
cp src/main/resources/* classes/
jar --create --file Quench.jar -C classes .
```

## Configuration

Everything lives in `plugins/Quench/config.yml` and is hot-reloadable with `/forge reload`.

### Rounds

| Key | Default | Description |
|---|---|---|
| `currency-objective` | `money` | scoreboard objective used as currency |
| `free-rounds-per-day` | `2` | free rounds per day |
| `round-price` | `1000` | price per round afterwards |
| `cancel-fine` | `100` | abandoning a round |
| `round-timeout-seconds` | `3600` | a round expires after this, everything is removed |
| `collect-fine` | `500` | taking the sword off the anvil |
| `abandon-fine` | `200` | pressing F to give up |
| `reforge-limit` | `1` | re-forges per sword |

### Activation

| Key | Default | Description |
|---|---|---|
| `activation.required` | `false` | `false` = the core is a complete game on its own (same as 1.1.0). `true` = the core stays **dormant** until an addon (or `/forge activate`) activates it: no listeners, no structures, `/forge` hands out nothing, just one log line. |

### Hammering

| Key | Default | Description |
|---|---|---|
| `success-bonus` | `10` | base rate = `100 - level*10 + this` |
| `rate-drop-min` / `rate-drop-max` | `1.2` / `1.7` | rate lost per hit |
| `min-success-rate` | `5` | floor |
| `abandon-hint-rate` | `35` | below this the "press F" hint is shown |
| `hit-success` / `hit-big` | `0.62` / `0.36` | share of `+1` / `+3` on a hit (rest = "no change") |
| `miss-nothing` | `0.03` | share of "nothing happens" on a miss |
| `break-share-by-level` | `[0.50, 0.45, 0.35, 0.25, 0.15, 0.10]` | share of *shatter* on a miss, **per level** (rest = damage) |
| `zen-min-hammers` / `zen-max-hammers` | `6` / `8` | hits needed to enter zen |
| `zen-charges` | `4` | hits protected by zen |

> The **per-level break rate is intentional**: high at low levels (so farming Lv.0–1 swords is
> not profitable) and low at high levels (so Lv.5 actually exists). A 50 000-sword simulation puts
> the Lv.5 rate at roughly **9.7 %**.

### Traits & prices

| Key | Default | Description |
|---|---|---|
| `trait-chance` | `0.6` | chance to roll a trait on level-up |
| `trait-positive-weight` | `0.7` | chance the rolled trait is positive |
| `traits` | 8 entries | the trait pool, `income` is the price modifier |
| `price-ranges.0` … `.5` | see below | price range per level |
| `unsold-fine-chance` / `unsold-fine` | `0.5` / `200` | dropping a raw blank with Q |

### Customer orders

| Key | Default | Description |
|---|---|---|
| `order-level-weights` | `[20,40,20,10,7,3]` | weight of Lv.0…Lv.5 requests |
| `order-demanding-chance` | `0.1` | chance of a demanding customer |
| `order-demanding-fine` | `1000` | fine when a demanding customer gets a broken/unfit sword |
| `order-bonus` | `0.2` | payout bonus when the order is fulfilled |
| `order-match-chance` | `0.8` | chance that a rolled trait matches the request |
| `order-reject-loss` | `200` | loss when the customer refuses the sword |

### Display offsets

`plugins/Quench/display.yml`, generated and tuned by `/forge tune`:

```yaml
x: 0.0            # horizontal offset
y: 0.0            # vertical offset
z: 0.0
yaw: 35.0         # sword heading (compensates the 55° roll of a held item)
center-x: -0.68   # where the sword's visual centre sits in the armor stand's local space
center-z: -0.49
```

## Numbers & balance

### Level names

| Level | Name | Price range (coins) |
|---|---|---|
| Lv.0 | 粗胚 · 未成之刃 | 0 – 200 |
| Lv.1 | 寻常 · 新锻之剑 | 200 – 500 |
| Lv.2 | 精良 · 寒芒长剑 | 500 – 800 |
| Lv.3 | 史诗 · 千锤利刃 | 500 – 1000 |
| Lv.4 | 传说 · 无名神兵 | 1000 – 5000 |
| Lv.5 | ✦ 神话之剑 ✦ | 5000 – 10000 |

```
quality = 0.65 * (successes in this level / 10) + 0.35 * (current success rate / 100)
price   = lerp(min, max, quality) * (1 + sum of trait income modifiers)
```

### Traits

| Name | Income |
|---|---|
| 闪亮的 (shiny) | +15 % |
| 锋利的 (sharp) | +20 % |
| 坚硬的 (hard) | +10 % |
| 珍贵的 (precious) | +10 % |
| 无瑕的 (flawless) | +25 % |
| 碎裂的 (cracked) | −30 % |
| 生锈的 (rusty) | −20 % |
| 迟钝的 (dull) | −15 % |

### Base success rate

`Lv.0 100 % / Lv.1 100 % / Lv.2 90 % / Lv.3 80 % / Lv.4 70 % / Lv.5 60 %`

## Compatibility

> **Scope.** This plugin was written for **my own server (SkyLegacy)** and is published as-is.
> The economy layer and the integrations with other systems were built for my own plugin suite
> and are **not yet compatible with third-party plugins** (no Vault / PlaceholderAPI support).
> The forging gameplay works anywhere, but the "sell the sword for money" step has to be wired
> to your own economy by overriding `balance()` / `setBalance()` in `QuenchPlugin`.

- **Paper 1.20.1** (`api-version: 1.20`), Java 17.
- Works alongside the **SkySkill** sword-skill plugin: SkySkill recognises the
  `quench:forge_kind` PDC tag and does **not** treat forged swords as skill weapons
  (no skills, and it does not swallow the Q key used for selling).
  If your skill plugin lacks this check, it will intercept `Q` and selling breaks — skip items
  carrying that tag in the other plugin.
- Swords are rendered with **armor stands only** — no display entities — so plain 1.20.1 is enough.

## Addon API

**1.2.0** turned the sword-only assumptions into a small, runtime-extensible core. The built-in
gameplay, its numbers and its messages are unchanged — an addon can add its own *item types*,
*traits* and *blueprints* without touching Quench's code.

```java
public void onEnable() {
    QuenchAPI api = QuenchAPI.get();
    if (api == null) {
        return;                                   // Quench not installed
    }
    api.activate(this);                           // handshake: "I'm here, start the core"
    api.registerTrait(this, new QuenchTrait("soul", "噬魂的", "§5", 0.25D));
    api.registerBlueprint(this, QuenchBlueprint.builder("greatsword", myType)
            .materials(Material.IRON_SWORD)
            .blank(Material.STONE_SWORD)
            .displayName("§6§l裁决巨剑")
            .build());
}

public void onDisable() {
    QuenchAPI api = QuenchAPI.get();
    if (api != null) {
        api.unregisterAll(this);
    }
}
```

- **`QuenchAPI`** — items (`item()`, `isQuenchItem()`), level / progress / traits / price,
  registries, activation. Everything is null-safe.
- **`QuenchItemType`** — 10 built-in types (`sword`, `axe`, `pickaxe`, `shovel`, `hoe`, `helmet`,
  `chestplate`, `leggings`, `boots`, `shield`); each carries the display noun, the level-up
  appearance pool, the title ladder, `maxLevel` and `progressPerLevel`.
- **`QuenchTrait`** — runtime traits with an optional per-type filter; the 8 config traits are
  just the `builtin` ones and are still rebuilt by `/forge reload`.
- **`QuenchBlueprint`** — "materials → product"; the built-in `sword` blueprint is what `/forge`
  hands out, exactly as before.
- **Events** — `QuenchActivationEvent`, `QuenchHammerEvent` (cancel a hit / change its rate),
  `QuenchSellEvent` (cancel a sale / change the price).
- **Old items** — nothing to migrate: items from 1.1.0 have no `forge_type` tag and are detected
  as `sword` by material.

Full guide: **[docs/ADDONS.md](docs/ADDONS.md)**.

## Naming & IP

All in-game names (sword titles, traits, item names) are **self-coined generic Chinese
descriptors**. No proper names from any identifiable work are used:

- Titles: 粗胚 · 未成之刃 / 寻常 · 新锻之剑 / 精良 · 寒芒长剑 / 史诗 · 千锤利刃 /
  传说 · 无名神兵 / ✦ 神话之剑 ✦
- Traits: 闪亮的 / 锋利的 / 坚硬的 / 珍贵的 / 无瑕的 / 碎裂的 / 生锈的 / 迟钝的
- Items: 神匠铁砧 / 玄铁锻魂锤 / 未成形的剑胚 / 炽热之剑

See [docs/NAMES_AND_IP.md](docs/NAMES_AND_IP.md) for the per-name assessment.

## License

[GNU General Public License v3.0](LICENSE) © 2026 SkyLegacy

---

# 中文说明

> *Quench* 只是一个英文普通词，这里作为插件名使用。本项目与任何其他使用 *Quench* 之名的产品、
> 品牌或商标均无关联，也未获其认可或授权。

> Minecraft **Paper 1.20.1** 的锻剑（锻造）玩法插件。
> 接单 → 烧红 → 上砧 → 敲击 → 出词条 → 卖给客人，一整套「打铁铺子」的循环，**全程无 GUI**。

## 这是什么

| 烧红 | 上砧 | 水淬 |
|:---:|:---:|:---:|
| ![剑胚在营火上烧红](docs/images/1-heat.webp) | ![锻好的剑平躺在铁砧上](docs/images/2-anvil.webp) | ![剑放进水槽里水淬](docs/images/3-quench.webp) |

- `/forge` 领一炉料：**铁砧 ×1 + 剑胚 ×3 + 锤子 ×1**，同时接下一位客人的订单；
- 放下铁砧 → 旁边自动点起**营火**；
- 剑胚右键营火 → 烧红 2 秒 → **炽热之剑**；
- 炽热剑右键铁砧 → 剑**平躺**在砧上；
- 拿锤子**左键**敲 → 成功率逐锤下降，攒够成功次数**升级**（Lv.0 ~ Lv.5）；
- 升级按概率出**词条**（8 个：5 正 3 负），词条影响售价；
- 按 **Q** 卖给行商，或卖给**客人订单**（等级 + 词条要求，达标加价 20%）；
- 三把剑处理完，铁砧和营火自动熄灭，可以接下一单。

几个刻意做成「手感」的细节：

- 成功率是**每把剑自己的状态**（存在物品 PDC 上），一锤一锤往下掉；
- **升级会把成功率恢复**到该等级的初始值（恢复，但不是回满）；
- 「入神」是周期性的保护窗口，每攒 6~8 锤触发一次，给 4 锤不会碎裂；
- 剑用盔甲架摆，**绕剑自己的中心旋转**，调角度不会甩飞；
- 敲击反馈走**屏幕中央副标题**，聊天栏只留大事，不挡视线；
- 每锤都有**铁砧敲击音效**（附魔/修理那种「铛」）。

## 玩法

| 步骤 | 操作 | 说明 |
|---|---|---|
| 1 | `/forge` | 领一炉料，同时接下一位客人的订单 |
| 2 | 右键地面放铁砧 | 需要 5 格宽 × 3 格高的空地，旁边会自动点营火 |
| 3 | 剑胚右键营火 | 2 秒后变「炽热之剑」 |
| 4 | 炽热剑右键铁砧 | 剑平躺在砧上（**不会弹铁砧 GUI**） |
| 5 | 锤子**左键**铁砧 | 1 秒 1 锤；action bar 显示成功率/损坏/碎裂/进度/入神 |
| 6 | **空手**右键铁砧 | 把剑取下来（罚 `collect-fine`，算处理掉一把） |
| 7 | 手持剑按 **Q** | 卖给客人 / 行商 |
| 8 | 手持剑按 **F** | 放弃这把敲不动的剑（罚 `abandon-fine`） |
| 9 | 已锻剑右键营火 | **回炉重开**（每把 1 次，等级和词条保留） |

## 命令与权限

| 命令 | 权限 | 说明 |
|---|---|---|
| `/forge` | `quench.use`（默认所有人） | 领一炉 / 接一单 |
| `/forge cancel` | 同上 | 退掉这一炉（罚 `cancel-fine`） |
| `/forge order` | 同上 | 查看当前客人要什么 |
| `/forge help` | 同上 | 玩法提示 |
| `/forge reload` | `quench.admin` | 重载 `config.yml` |
| `/forge status` | `quench.admin` | 核心状态 + 各注册表里内置/附属各有多少 |
| `/forge activate` | `quench.admin` | 自测：把待机的核心叫醒（`activation.required: true` 时用） |
| `/forge tune <x\|y\|z\|yaw\|cx\|cz> <增量>` | `quench.admin` | 微调剑的摆放（存 `display.yml`） |
| `/forge tune reset` | `quench.admin` | 摆放偏移归零 |

别名：`/duanjian`、`/锻剑`。

## 安装

1. 服务端：**Paper 1.20.1**，**Java 17**；
2. 把 `Quench-x.y.z.jar` 丢进 `plugins/`；
3. 启动一次生成 `plugins/Quench/config.yml`；
4. 改完用 `/forge reload`（或重启）。

经济系统用的是**计分板**（默认 objective `money`），不依赖任何经济插件。
想接 Vault / 其它货币，改 `QuenchPlugin` 里 `balance()` / `setBalance()` 即可。

## 构建

```bash
mvn clean package
# 产物：target/Quench-1.2.0.jar
```

只依赖 `io.papermc.paper:paper-api:1.20.1-R0.1-SNAPSHOT`（`provided`），不需要 shade 任何东西。

## 配置

全部在 `plugins/Quench/config.yml`，热重载 `/forge reload`。完整键表见上方英文表格
（`Rounds` / `Hammering` / `Traits & prices` / `Customer orders` / `Display offsets`）。

关键点：

- `success-bonus`：各等级初始成功率 = `100 - 等级×10 + 这个值`；
- `break-share-by-level`：**碎裂率按等级递增递减**，低级高（防刷钱）、高级低（让 Lv.5 出得来），
  模拟 5 万把，Lv.5 出世率约 **9.7%**；
- `price-ranges`：`q = 0.65×(本级进度/10) + 0.35×(当前成功率/100)`，
  `价 = 区间按 q 插值 × (1 + 词条收入合计)`；
- `activation.required`：`false`（默认）= 核心自己就是完整玩法，和 1.1.0 一样；
  `true` = 没人激活就**待机**（不挂监听器、不发东西、只记日志），
  作者自测用 `/forge activate`，附属在 `onEnable` 里调 `QuenchAPI.get().activate(this)`。

## 兼容性

> **适用范围。** 本插件是给**我自己服务器（SkyLegacy）**写的，按现状开源。
> 经济系统以及与其他系统的联动，都是为我自己的插件体系做的，
> **尚未适配第三方插件**（没有 Vault / PlaceholderAPI 支持）。
> 锻剑玩法本身在哪都能跑，但"卖剑给钱"这一步要自己改
> `QuenchPlugin` 里的 `balance()` / `setBalance()` 去接你的经济系统。

- **Paper 1.20.1**，Java 17；
- 与 **SkySkill** 剑技系统共存：SkySkill 识别 `quench:forge_kind` 标记，
  **不会把锻剑的剑当成剑技武器**（不触发剑技、也不吞掉 Q 键售卖）；
- 剑用盔甲架摆，**不依赖展示实体**。

## 附属 API

**1.2.0** 把原来写死在"剑"上的判定抽成了运行时注册表，内置玩法、数值、文案全部没动。
附属插件可以注册自己的**工件类型 / 词条 / 蓝图**，不用改 Quench 的源码：

```java
public void onEnable() {
    QuenchAPI api = QuenchAPI.get();
    if (api == null) {
        return;                                   // 没装 Quench
    }
    api.activate(this);                           // 握手：告诉核心"我在跑"
    api.registerTrait(this, new QuenchTrait("soul", "噬魂的", "§5", 0.25D));
    api.registerBlueprint(this, QuenchBlueprint.builder("greatsword", myType)
            .materials(Material.IRON_SWORD)
            .blank(Material.STONE_SWORD)
            .displayName("§6§l裁决巨剑")
            .build());
}

public void onDisable() {
    QuenchAPI api = QuenchAPI.get();
    if (api != null) {
        api.unregisterAll(this);
    }
}
```

- **`QuenchAPI`**：物品（`item()` / `isQuenchItem()`）、等级 / 进度 / 词条 / 价格、
  三张注册表、激活状态；所有方法对 null 都安全；
- **`QuenchItemType`**：内置 10 类（剑 / 斧 / 镐 / 锹 / 锄 / 头盔 / 胸甲 / 护腿 / 靴子 / 盾牌），
  每类带名词、升级外观池、称号表、`maxLevel`、`progressPerLevel`；
- **`QuenchTrait`**：运行时词条，可限定只对某几类工件生效；config 里那 8 条就是"内置"词条，
  `/forge reload` 照旧重建；
- **`QuenchBlueprint`**："材料 → 成品"；内置只有 `sword`（石剑胚 → 剑），就是原来的发放；
- **事件**：`QuenchActivationEvent`、`QuenchHammerEvent`（取消这一锤 / 改成功率）、
  `QuenchSellEvent`（取消售卖 / 改价）；
- **老物品不用迁移**：1.1.0 的剑没有 `forge_type` 标记，按材质认成 `sword`，照样能敲能卖。

完整指南见 **[docs/ADDONS.md](docs/ADDONS.md)**。

## 命名与版权

所有游戏内名字都是**自造的通用中文描述词**，不含任何有明确出处的作品专名。
逐条判断见 [docs/NAMES_AND_IP.md](docs/NAMES_AND_IP.md)（含中文原文）。

## 许可

[GNU General Public License v3.0](LICENSE) © 2026 SkyLegacy
