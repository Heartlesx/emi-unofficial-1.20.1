# 配方树选择界面

## 做什么

配方树窗口左上角显示已保存树的列表。可以点一行切换树，也可以点行末按钮删除。当前树显示灰色按钮，其他树显示亮色按钮。

## 界面行为

- 使用 Minecraft 原版 `widgets.png` 九切片按钮和已有的泥土背景，不额外铺黑色面板。
- 每行显示目标物品图标和名称；列表最多同时显示 8 行，更多内容可在列表区域滚动。
- 行末 `X` 使用亮色原版按钮；切换和删除按钮点击时播放原版 UI 点击音。
- 点击树选择和删除仅在 Forge 目标中作为本项目验证范围。

## 主要代码

- 绘制、列表命中检测、切换/删除和声音：[BoMScreen.java](../../../xplat/src/main/java/dev/emi/emi/screen/BoMScreen.java)
- 中文及英文界面文本：[zh_cn.json](../../../xplat/src/main/resources/assets/emi/lang/zh_cn.json)、[en_us.json](../../../xplat/src/main/resources/assets/emi/lang/en_us.json)

## 出问题先看

1. 确认当前实例实际加载的是 `emi-unofficial-<版本>-<Minecraft版本>-forge.jar`，不是旧的 EMI JAR。
2. 如果列表没有显示，先检查 `emi.json` 中是否有树；列表为空时界面会隐藏列表。
3. 如果不能切换或删除，检查鼠标是否点在行内或行末按钮上，并确认不是在滚动区域外操作。
4. 如果按钮状态不对，检查 `BoMScreen.java` 中普通和悬停纹理行，以及 `plan == BoM.tree` 的选中判断。

## 验证和限制

- Forge 构建已通过；用户提供截图确认列表视觉效果，并要求当前树为灰色、其他树和 `X` 为亮色。
- GUI 有固定的行高、宽度和最多 8 行可见范围；总树数上限由配方树功能控制为 10。
