# EMI Unofficial (Forge 1.20.1)

Unofficial build of [EMI](https://github.com/emi-fabric/emi) for Minecraft 1.20.1 Forge, with extra recipe tree features and GregTech recipe filling improvements.

> **This is not the official EMI.** Do not report bugs of this build to the EMI team.
> **This jar replaces the official EMI jar.** Both use the mod id `emi`; do not install them together.

## Features

### Recipe trees

- Keep multiple recipe trees and switch between them; collapsed trees remember everything.
- Up to 5 goals in one tree. Each goal gets its own column and amount, while materials and crafting steps are merged.
- `+` button next to "View Recipe Tree" adds the current recipe to the open tree.
- In crafting mode, goal products are pinned to the top of the sidebar and marked with a blue star.
- Crafting reminders also show the remaining amount in stacks (e.g. `12 stacks + 3`).
- Hovering an entry in "Total Cost" shows how much extra you carry (e.g. `314 extra / 4 stacks + 58`), with per-goal needs in multi-goal trees; tree nodes also show stack counts (e.g. `128 / 2 stacks`).
- Reset shortcut and fold state behave as before; see `docs/unofficial/`.

### Recipe filling

- Fixed a bug where recipes consuming more than one item per craft (common in GregTech) could not be filled: the planned amount per slot exceeded the slot limit, and the server refunded the whole stack to the player.
- Optional fluid filling: when `ui.ignore-fluid-ingredients` is disabled, EMI drains fluid containers from your inventory into the open GregTech machine's input tank.
  - Sources: GT fluid cells, GT fluid buckets, vanilla buckets, and fluid container items such as a super tank item with stored fluid.
  - Empty containers are returned to your inventory.
  - If the tank already holds the same fluid, only the difference is added. A tank holding a different fluid is left alone.
- The recipe tree and progress accounting now count fluids held in those containers and in the open machine's input tanks.
- Sophisticated Backpacks: items inside a carried backpack are counted as available even when its GUI is closed, and recipe filling can take them directly out of the backpack.
- Crafting Station (`craftingstation:crafting_station`) now uses a native fill handler, so recipes containing tools or other catalysts shift-fill to the maximum batch instead of a single set.

## Requirements

- Minecraft 1.20.1 + Forge (tested with Forge 47.4.3).
- GregTech CEu 7.4.1 for the GregTech features (tested in the Sky of Grind modpack).
- The official EMI jar must be removed (same mod id).
- **Multiplayer:** fluid filling needs this jar on the server too. Without it the client falls back to item-only filling; no crash or disconnect.

## Download

Download the jar from [Releases](https://github.com/Heartlesx/emi-unofficial-1.20.1/releases).

File name: `emi-unofficial-2.0.0-1.20.1-forge.jar`

## Install

1. Install Forge 1.20.1.
2. Remove any official EMI jar from `mods/`.
3. Put the downloaded jar into `mods/`.
4. Launch the game.

## Fluid filling

1. Open the EMI config (gear button on the sidebar) or edit `config/emi.css`.
2. Set `ui.ignore-fluid-ingredients: false;` (default is `true`, items only).
3. Keep the fluid containers in your inventory or hotbar.
4. Shift+left-click a crafting reminder node, or Shift-click the recipe's fill button while the machine screen is open.

Limits:

- Only the open GT single-block machine's **input** tanks are targeted.
- Only containers in the player's inventory/hotbar are used. Placed tanks, chests and AE networks are not read.
- A machine tank already holding a different fluid is not filled.
- Filling stops at the recipe's need and at the tank's free space; it will not drain every container you own.

## Compatibility and known limits

- Forge 1.20.1 only. Fabric and NeoForge are not built or tested by this project.
- GregTech tank access is done by reflection over LDlib widget internals. A very different GT version may disable fluid filling; the game then falls back to item-only filling.
- The config file is `config/emi.css`, not `emi.json`. Recipe trees and favourites are stored in `emi.json` in the game directory.
- Detailed notes (Chinese): [`docs/unofficial/`](docs/unofficial/).

## Build from source

JDK 17 is required (newer JDKs may fail the Gradle build).

Windows PowerShell:

```powershell
$env:JAVA_HOME = '<JDK 17 directory>'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$env:RELEASE = '1'
.\gradlew.bat :forge:remapJar
```

Output: `forge/build/libs/emi-unofficial-2.0.0-1.20.1-forge.jar`

See [`docs/unofficial/build-and-release.md`](docs/unofficial/build-and-release.md) for details.

## Credits and license

Based on EMI by Emi and contributors, licensed under the MIT License. See [LICENSE](LICENSE).
Modified and repackaged by Extras_RawStyle. Not affiliated with or endorsed by the EMI team.

---

## 中文说明

这是 [EMI](https://github.com/emi-fabric/emi) 的非官方 Forge 1.20.1 修改版，不是官方发布，**不要向 EMI 官方反馈本版本的 bug**。

**它会替换官方 EMI**（模组 ID 相同，都是 `emi`），不要两个一起装。

### 主要功能

- 多棵配方树、收起记忆、最多 5 个目标；合成界面可用 `+` 把当前配方加入当前树。
- 制作模式下目标产物置顶并带蓝色星标；待制作提示显示“还剩 N 组”。
- 悬停「总耗材」里的材料会显示比需求多拿了多少（如「多出 314 个 / 4组58个」），多目标树会逐个目标列出需求量；树上节点悬停也会显示「128 个 / 2组」。
- 修复“尽可能合成”在 GT 机器上有时完全填不进去的问题（每槽数量超过上限被整份退回）。
- 可选流体填充：关闭“忽略流体材料”后，从背包里的 GT 流体单元/各种桶/原版桶/带流体的超级缸物品抽流体，灌进当前打开的 GT 单方块机器的输入 tank，空容器还回背包。
- 配方树和待制作提示会把容器里、以及当前打开机器 tank 里的流体算作已有材料。
- 精妙背包：不打开背包界面也能识别里面的物品，配方填充可以直接从背包里取（从背包抽物品需要服务端也装本 jar）。
- 合成站（Crafting Station）使用 EMI 原生填充处理器，含锉刀/锤子等工具的配方 shift 能填满，不再只填一份。

### 使用前提

- Minecraft 1.20.1 + Forge（测试用 47.4.3）。
- GT 相关功能在 GTCEu 7.4.1 上验证（Sky of Grind 整合包）。
- 先删掉官方 EMI 的 jar。
- 联机时服务端也要装这个 jar，否则只填物品。

### 开关

EMI 配置界面或 `config/emi.css` 中的 `ui.ignore-fluid-ingredients`：

- `true`（默认）：只填物品，忽略流体；
- `false`：尝试从背包容器抽流体灌进机器。

更多细节（中文）见 [`docs/unofficial/`](docs/unofficial/)。
