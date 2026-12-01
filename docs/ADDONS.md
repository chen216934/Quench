# 附属开发指南 · Addon guide

> 适用于 **Quench 1.2.0+**。核心（锻造流程 / 数值 / 文案）没有变，1.2.0 只是把原来写死在
> "剑"上的判定抽成了四张可在运行时注册的表，供其他插件接入。
>
> Applies to **Quench 1.2.0+**. The core gameplay is unchanged; 1.2.0 only turns the
> sword-only assumptions into four runtime registries that other plugins can extend.
> 本文以中文为主；类名、方法名和 PDC key 就是英文字典。

- [1. 依赖与激活握手](#1-依赖与激活握手)
- [2. 数据模型](#2-数据模型)
- [3. 工件类型 `QuenchItemType`](#3-工件类型-quenchitemtype)
- [4. 词条 `QuenchTrait`](#4-词条-quenchtrait)
- [5. 蓝图 `QuenchBlueprint`](#5-蓝图-quenchblueprint)
- [6. 事件](#6-事件)
- [7. 限制与注意](#7-限制与注意)

---

## 1. 依赖与激活握手

`plugin.yml`：

```yaml
depend: [Quench]
```

`onEnable` 里拿 API、注册东西、**激活核心**：

```java
QuenchAPI api = QuenchAPI.get();
if (api == null) {
    return;                        // 没装 Quench
}
api.activate(this);                // 告诉核心"我在跑，可以开工了"（幂等）
```

`onDisable` 里把自己注册的东西收走，免得热重载留下脏数据：

```java
QuenchAPI api = QuenchAPI.get();
if (api != null) {
    api.unregisterAll(this);
}
```

### 关于 `activation.required`

| 配置 | 行为 |
|---|---|
| `false`（默认） | 核心自己就是完整玩法，`/forge` 直接能玩；附属只是"加料" |
| `true` | **必须有人激活**才启用：没人激活时核心待机——不注册监听器、不生成锻炉、`/forge` 不发东西，只记一条日志 |

激活来源有三个，效果一样：

1. 附属 `onEnable` 里 `api.activate(this)`；
2. 核心 onEnable 时同步抛出的 `QuenchActivationEvent`（`event.activate(this)`，适合比 Quench 先启用的插件）；
3. 管理员 `/forge activate`（归属记成 `selftest`，只为自测）。

`/forge status` 能看到当前状态、激活方、以及四张表里内置/附属各有多少。

> 待机 → 运行只会发生一次（第一次激活），运行中的核心不会因为某个附属卸载而关掉。

---

## 2. 数据模型

东西都是普通原版物品，只靠 **PDC 标记**辨认（命名空间 `quench:`，1.1.0 的老物品照样认）：

| Key | 类型 | 含义 |
|---|---|---|
| `forge_kind` | String | `anvil` / `hammer` / `sword`（胚子）/ `hotsword`（烧红）/ `forged`（上过砧） |
| `forge_round` | String | 这一炉的炉号 |
| `forge_owner` | String | 领取人 UUID |
| `forge_level` / `forge_good` / `forge_hits` / `forge_rate` | Int/Int/Int/Double | 等级 / 本级进度 / 已敲锤数 / 下一锤成功率 |
| `forge_zen` / `forge_zen_need` / `forge_zen_gauge` | Int | 入神保护（剩余锤数 / 还差几锤 / 已攒几锤） |
| `forge_traits` | String | 词条 id，英文逗号分隔 |
| `forge_settled` | String | 已经结算过（卖过/收藏过）的炉号 |
| `forge_reforge` | Int | 回炉重开次数 |
| `forge_quenched` | Int | 1 = 水淬过（淬过才能卖/收藏） |
| `forge_type` | String | **1.2.0 新增**：工件类型 id；老物品没有，按材质兜底成 `sword` |
| `forge_blueprint` | String | **1.2.0 新增**：用的是哪张蓝图 |

不想自己读 PDC 就用句柄：

```java
QuenchItem item = api.item(stack);     // 不是锻剑的东西返回 null
if (item != null && item.forged() && item.quenched()) {
    int level = item.level();
    double rate = item.rate();
    List<String> traits = item.traits();
    QuenchItemType type = item.type();          // 剑 / 斧 / 头盔……
    QuenchBlueprint bp = item.blueprint();      // 可能 null
    item.setLevel(level + 1);                   // 顺带清本级进度
    api.refresh(player);                        // 让名字/lore 重新渲染
}
```

---

## 3. 工件类型 `QuenchItemType`

一个类型只描述"这一类东西叫什么、升级时换什么外观、几级封顶"，**不含玩法数值**
（成功率、碎裂率、词条概率仍然共用 `config.yml` 里那一套）。

内置 10 种，id 固定：`sword` / `axe` / `pickaxe` / `shovel` / `hoe` /
`helmet` / `chestplate` / `leggings` / `boots` / `shield`。

```java
QuenchItemType greatsword = QuenchItemType.builder("greatsword", "巨剑")   // id, 中文名词
        .classifier("把")                                                  // 量词
        .maxLevel(5)
        .progressPerLevel(10)                                              // 升一级要几次成功
        .blanks(Material.STONE_SWORD, Material.IRON_SWORD)                 // 哪些材质算"这一类"
        .appearances(Material.STONE_SWORD, Material.IRON_SWORD, Material.DIAMOND_SWORD) // 升级随机外观
        .titles("粗胚", "寻常", "精良", "史诗", "传说", "神话")            // Lv.0 → Lv.5
        .build();

api.registerItemType(this, greatsword);    // id 冲突返回 false（内置 id 不许覆盖）
```

- `maxLevel` / `progressPerLevel` 会真的改变敲击的升级判定；
- **价格区间仍按等级 0~5 取** `price-ranges`，等级超过 5 的类型会按 Lv.5 的区间算；
- 升级时若没有可用外观，就不换材质。

---

## 4. 词条 `QuenchTrait`

```java
api.registerTrait(this, new QuenchTrait("soul", "噬魂的", "§5", 0.25D));
// 只对斧类生效：
api.registerTrait(this, new QuenchTrait("mountain", "开山的", "§2", 0.10D, Arrays.asList("axe")));
```

- `income` 是**售价修正比例**（`0.25` = +25%），核心只认这一个数值效果；
  别的效果由你自己的监听器实现（比如监听 `QuenchHammerEvent`）；
- 可选第 5 个参数限定生效的工件类型 id（空/`null` = 全部）；
- 内置 8 条来自 `config.yml` 的 `traits:`，每次 `/forge reload` 按配置重建；
  **附属注册的词条不会被 reload 冲掉**；
- 一把工件不会重复抽到同一个词条；`trait-chance` / `trait-positive-weight` 仍由配置控制。

---

## 5. 蓝图 `QuenchBlueprint`

蓝图 = 「材料 → 成品」，决定 `/forge` 发什么胚子、成品叫什么、属于哪个类型：

```java
api.registerBlueprint(this, QuenchBlueprint.builder("greatsword", greatsword)
        .materials(Material.IRON_SWORD)      // 哪些材料算这一炉的
        .blank(Material.STONE_SWORD)         // /forge 发下来的胚子
        .product(Material.IRON_SWORD)        // 上砧后换成的成品外观（可省）
        .displayName("§6§l裁决巨剑")          // 成品名字（可省 = 用类型的称号表）
        .build());

api.setPrimaryBlueprint("greatsword");       // 让 /forge 发这一种（不设就是内置的剑）
```

- 内置只有一张：`sword`（石剑胚 → 剑），就是 1.1.0 的发放；
- 物品发放时会在 PDC 写 `forge_type` 和 `forge_blueprint`，之后一路跟着走；

---

## 6. 事件

| 事件 | 时机 | 能做什么 |
|---|---|---|
| `QuenchActivationEvent` | 核心 onEnable，同步抛一次 | `activate(this)` 激活核心 |
| `QuenchHammerEvent` | 每一锤**判定前** | 取消这一锤（`setCancelled(true)`）、改这次成功率（`setSuccessRate`） |
| `QuenchSellEvent` | 售价结算前 | 取消这次售卖、改价格 |

> `QuenchHammerEvent` 在 1.2.0 才真正接进敲击判定；没有监听者时判定与 1.1.0 完全一致。

---

## 7. 限制与注意

- **内置 id 不许覆盖**：`sword` 类型的称号、外观、内置 8 条词条 id 都不能用 `register` 顶掉，
  要不同表现请注册自己的类型/词条，并让附属自己发对应物品。
- **价格区间**（`price-ranges`）和**成功率曲线**（`success-bonus` 等）仍是全局的，
  1.2.0 还没有"每种类型一套数值"。
- **售卖 / 客人订单**沿用核心那一套：订单按等级 + 词条判定，附属工件同样参与；
  想要完全不同的结算，用 `QuenchSellEvent` 接管价格，或干脆不让自己的工件带 `forged` 标记。
- 多张蓝图如果都接受同一个材质，`byInput` 会取**先注册**的那张；给物品写 `forge_blueprint`
  后就不再有歧义。
- 核心自己那台"铁砧/营火/水槽"仍然是铁砧玩法；铁砧修复、附魔台、工作台的接管还没做（下一轮）。
