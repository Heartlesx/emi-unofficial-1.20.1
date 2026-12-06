# 在 ATM9 Expert 里手动安装 EMI 并与 JEI 共存

## 适用场景

- 整合包：All the Mods 9 Expert（1.20.1 Forge），本身不带 EMI。
- 手动放入 `emi-unofficial-2.0.0-1.20.1-forge.jar`。
- **必须保留 JEI**：包内 `JustEnoughProfessions` 等模组硬依赖 JEI，删掉 JEI 会 FML 启动崩溃（`requires jei ... Currently, jei is not installed`）。目标是让 EMI 当主查看器，JEI 只作为配方数据来源。

## 症状和原因

| 症状 | 原因 |
| --- | --- |
| 按钮重叠、翻页箭头叠两层 | JEI 的原料/书签覆盖层和 `neiaddon`（NEI Features for JEI）的书签面板，与 EMI 的侧栏画在同一位置 |
| Ctrl+左键不取物，只查配方 | EMI 默认 `cheat-mode: creative`，生存模式不启用；点击落在 JEI 列表上不会触发 EMI；服务端还要求权限等级 ≥2 |
| 按 A 不能收藏 | A 同时绑了 EMI 收藏、JEI 书签、neiaddon 书签；neiaddon 在按键预处理阶段取消 A，EMI 收不到 |

## 解决步骤

以下路径都相对于游戏实例目录（例如 `...\versions\All the Mods 9 Expert - ATM9 E\`）。

### 1. 关闭 JEI 覆盖层，但保留 JEI 本体

编辑 `config\jei\client\jei-client.ini`，在 `[ingredientList]` 段改：

```ini
overlaysEnabled = false
hideIngredientsWhenNotSearching = true
```

`config\jei\client\default\jei-client.ini` 同样改一遍，作为新世界的默认值。

也可以在游戏内点 JEI 的设置按钮，关闭“显示 JEI 覆盖层”。

这只会隐藏 JEI 自己的物品列表和书签栏，JEI 的配方注册还在，EMI 仍然能通过 JEMI 读取 JEI 的配方数据。

### 2. 关闭 neiaddon 的书签面板

编辑 `config\neiaddon-client.toml`：

```toml
bookmarksVisible = false
```

NEI Features 的左侧书签面板会和 EMI 的收藏侧栏重叠，关掉后只保 EMI 的收藏栏。

### 3. 开启 EMI 作弊取物

编辑 `config\emi.css` 的 `#general` 段：

```css
cheat-mode: true;
```

还要满足两个条件：

- 世界必须允许作弊（单人存档开“允许作弊”；服务器需要 OP 权限等级 ≥2）。
- **在 EMI 自己的物品侧栏里**按 Ctrl+左键。不要在 JEI 列表里点，也不要在配方界面的材料/产物上点——配方界面里的 Ctrl+左键本来就是查配方，这是 EMI 的设计。

默认按键：

- `Ctrl + 左键`：给一组进背包
- `Ctrl + 右键`：给一个进背包
- `Ctrl + 中键`：给一个到光标

### 4. 把 A 键留给 EMI

编辑 `options.txt`：

```text
key_key.jei.bookmark:key.keyboard.unknown
key_key.neiaddon.bookmark_add:key.keyboard.unknown
```

或者在“控制”里把 JEI / neiaddon 的书签键改到别的键（例如 B），不要再占用 A。

改完之后 A 只触发 EMI 收藏。注意：EMI 的搜索栏有焦点时，A 会被当成输入字符；先点一下空白处再按 A。

## 验证清单

1. 打开背包：右侧只有 EMI 的物品列表，JEI 不再叠一层翻页按钮。
2. 左侧只剩 EMI 的收藏栏，neiaddon 书签面板消失。
3. 在 EMI 物品侧栏里 Ctrl+左键，一组物品进背包。
4. 在 EMI 列表里按 A，物品进入收藏；在 EMI 配方界面里对材料/产物按 A，也能收藏。
5. JEI 提供的配方分类仍然能在 EMI 里看到。

## 回滚

改动前备份的文件都带 `.bak-emi-fix` 后缀：

- `options.txt.bak-emi-fix`
- `config\emi.css.bak-emi-fix`
- `config\jei\client\jei-client.ini.bak-emi-fix`
- `config\jei\client\default\jei-client.ini.bak-emi-fix`
- `config\neiaddon-client.toml.bak-emi-fix`

需要恢复时把备份覆盖回原名即可。

## 注意事项

- **不要删 JEI 的 jar**。包里有模组硬依赖它，删了会启动崩溃。
- JEI 的搜索框可能还残留一个放大镜/输入框；列表已经隐藏，不影响 EMI 使用。
- Tinkers Construct 的 3 条 JEI 配方（实体熔炼、切割）在 EMI 导入时会报空指针，只影响这几页在 EMI 里的显示，不崩游戏。
- 以上配置在 EMI Unofficial 2.0.0 + JEI 15.75.0.244 + neiaddon 1.3.1 + ATM9 Expert 上验证通过。
