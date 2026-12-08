# AE2 合成计划与合成状态界面的 EMI 支持

## 现象

AE2 下单后点「下一页」进入「合成计划」界面时，EMI 侧栏消失，无法搜索、收藏，也无法在条目上用 `A` / `R` / `U` 做收藏和配方查询；点「开始」进入「合成状态」界面后同样消失。同一个 AE 终端界面里 EMI 正常。

## 原因

- 合成计划界面是 `appeng.client.gui.me.crafting.CraftConfirmScreen`，合成状态界面是 `CraftingStatusScreen`（继承 `CraftingCPUScreen`），都继承 `AEBaseScreen`（本质是 `HandledScreen`），但它们的菜单没有任何原版 `Slot`，列表由表格渲染器自绘。
- EMI 的 `EmiScreenBase.of` 对 `HandledScreen` 要求 `screenHandler.slots` 非空，因此返回空 base，侧栏、搜索和按键交互全部关闭。
- AE2 自带的 EMI 集成虽然注册了通用 `EmiAeBaseScreenStackProvider`，但表格返回的 `GenericStack` 数量是 0，转换后被 EMI 判为空栈。

## 做法

`xplat/src/main/java/dev/emi/emi/ae2/Ae2CraftConfirmPlugin.java`，只在检测到 AE2 时生效，不改 mixin、不加 AE2 编译依赖：

- `addScreenBoundsProvider`：为 `CraftConfirmScreen` 和 `CraftingStatusScreen` 分别提供 `x`/`y`/`backgroundWidth`/`backgroundHeight` 边界，让 EMI 重新识别这两个界面。
- `addStackProvider`：调用 AE2 的 `getStackUnderMouse` 取鼠标下条目（该方法从公共父类 `AEBaseScreen` 反射获取），物品用 `AEItemKey.toStack()`、其他类型用 `EmiStackHelper.toEmiStack` 转换，并统一把数量归一为 1。
- 返回的 `EmiStackInteraction` 是 `clickable = false`：悬停时保留 AE2 原生的「可用/缺失/正在合成数量」tooltip，EMI 不重复绘制；`A` / `R` / `U` 走 `notClick = true` 的查询路径，仍然生效。

## 版本记录

- 2.1.0：支持「合成计划」`CraftConfirmScreen`。
- 2.1.2：补上「合成状态」`CraftingStatusScreen`。

## 适用版本与失效表现

- 针对 AE2 Forge 15.4.x（开发验证于 15.4.12）的内部类名反射；AE2 大版本改动导致类或方法找不到时，只记一条 EMI 警告并跳过对应界面，不影响启动和游戏。
- 按精确类名注册，不覆盖其子类；新增界面时需要在 `CRAFTING_SCREENS` 里补类名。

## 已知取舍

- 左键点击表格条目不会触发 EMI，保持 AE2 原生行为，避免 EMI tooltip 覆盖「可用/缺失/正在合成数量」。若以后需要左键查配方，需要把 `clickable` 打开并另行处理 tooltip 合并。
