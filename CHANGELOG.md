# Changelog

All notable changes to Quench. Version numbers follow `0.x.y` while the plugin is pre-1.0.

> **Renamed to Quench.** This project used to be called *SkyForge*. That name collides with the registered trademark of the MMO *Skyforge*, so everything was renamed: plugin name, Java package (`com.skylegacy.quench`), PDC namespace (`quench:forge_kind`) and the data folder (`plugins/Quench/`). Items handed out before the rename no longer carry a valid tag.

## 1.1.0

- **Random appearance on level-up**: a sword swaps to a random material on every level-up
  (stone / iron / golden / diamond / netherite — wooden is excluded). Level, traits and progress
  are all kept; only the material changes.

## 1.0.0

- **Public API**: `QuenchAPI` (read/modify level, progress, traits, price, balance) and
  `QuenchSellEvent` (cancel or change the price before a sale).
- **Economy adapter**: Vault -> scoreboard -> none. Detection is persisted in `economy.yml` so it is
  not retried every operation; `/forge reload` re-detects. With no economy every money operation is
  silently skipped and only admins get one warning.
- Water trough quenching, customer orders, three-block layout, subtitles, totem particles.

## 0.5.8

- **Fixed Q selling.** `PlayerDropItemEvent` fires *after* the server has already taken the item out
  of the inventory, so the old code (looking for a matching item in the inventory) could never find
  it and always printed "找不到要卖的那把剑". Selling now empties the dropped item stack instead
  (the event is cancelled, so nothing is restored) — the sword is consumed and the money is paid.

## 0.5.7

- **Final rule for taking a sword back**: anvil + **empty hand** + right-click takes the sword
  (no sneaking needed). Holding anything else shows a hint instead.

## 0.5.6

- Tried dropping the empty-hand requirement (rolled back in 0.5.7).

## 0.5.5

- **Block the vanilla anvil GUI**: right-clicking an anvil while holding any forge item
  (glowing sword / forged sword / hammer) is always cancelled.
- Hit feedback moved from chat to a **subtitle in the centre of the screen**; chat now only
  carries level-ups, shatters, sales and fines.
- **Anvil strike sound** on every hit (`BLOCK_ANVIL_USE`), plus dedicated sounds for shatter,
  level-up, zen and placing the sword on the anvil.

## 0.5.4

- **Fixed the rotation centre**: the sword hangs on the armor stand's arm, about 0.8 blocks off
  the axis, so rotating it flung the sword off the block. It now rotates **around its own centre**
  and stays on the block at any angle.
- `/forge tune` gained `cx` / `cz` to nudge the sword's local centre.

## 0.5.3

- Sword no longer floats: the armor stand is sunk so the sword rests **on the anvil top face /
  campfire top face**.
- New `/forge tune <x|y|z|yaw> <delta>` for live adjustments.

## 0.5.2

- **Balance locked in**: hit split `success 62% / big success 36% / no change 2%`;
  shatter share now **decreases with level** (`0.50/0.45/0.35/0.25/0.15/0.10`).
  A 50 000-sword simulation puts the **Lv.5 rate at ~9.7%**.
- Success rate drops `1.2–1.7` per hit and is restored to the level's base value on level-up.

## 0.5.1

- Sword no longer floats; **F to give up** (with a fine); lore / action bar show every outcome
  probability.
- **Zen rework**: repeatable, and hits made while zen is active do not count toward the next zen.
- **Success-rate rework**: per sword, decaying per hit, restored (not refilled) on level-up.
- Miss split changed to `damage / shatter / nothing`; Lv.5 customer weight lowered.

## 0.5.0

- **P5 customer orders**: one customer per round, level distribution, demanding customers,
  80% trait matching, half-price purchase, refusal with a 200 loss.
- **Re-forge**: right-click a campfire with a forged sword, keeps level and traits, once per sword.
- Fixed a bookkeeping bug where collect → re-forge → collect consumed a round slot twice
  (`consumeOnce`).

## 0.4.0

- **P4 traits & selling**: 8 traits, Q to sell, price formula, fine for selling raw blanks.
- Collect moved to right-click; the sword is tagged `forged` when placed on the anvil;
  added `/forge reload` and `/forge help`.

## 0.3.x

- Hammering switched to **left click**; round lifecycle (3 swords), 1-hour timeout,
  sneak right-click to collect; survival mode required.

## 0.2.0

- **P2 scene**: placing the anvil lights a campfire, blanks heat in 2 s, glowing sword lies on
  the anvil.

## 0.1.0

- **P1 handout & validation**: `/forge` gives a round, PDC tags, 5-slot inventory check,
  2 free rounds per day, 100 fine for cancelling.

---

## 中文摘要

> **已改名 Quench**：原名 SkyForge 与 MMO《Skyforge》的注册商标冲突，插件名、包名（`com.skylegacy.quench`）、PDC 命名空间（`quench:forge_kind`）、数据目录（`plugins/Quench/`）全部变更；改名之前发出去的物品不再带有效标记。

- **0.5.8** 修 Q 键售卖：事件触发时物品已经离开背包，原来「从背包里找」永远失败，现改为清空掉落物。
- **0.5.7** 取剑定稿：砧上有剑 + **空手**右键即可取下（不用蹲下）。
- **0.5.6** 试过去掉空手限制（0.5.7 已回滚）。
- **0.5.5** 拦掉原版铁砧 GUI；敲击反馈改屏幕中央副标题；加铁砧敲击音效。
- **0.5.4** 修正旋转中心，转角度不再把剑甩出方块。
- **0.5.3** 剑不再浮空，平放在砧面/营火面；新增 `/forge tune`。
- **0.5.2** 平衡定稿：成功 62% / 大成功 36% / 不变 2%，碎裂率按等级递减，Lv.5 约 9.7%。
- **0.5.1** F 键放弃、显示全部概率、入神与成功率重做（每把剑独立、升级恢复）。
- **0.5.0** 客人订单、回炉重开、修重复扣名额。
- **0.4.0** 词条与 Q 键售卖。
- **0.3.x** 左键敲击、一炉生命周期、超时、收藏。
- **0.2.0** 营地与烧红。
- **0.1.0** 发放与校验。
