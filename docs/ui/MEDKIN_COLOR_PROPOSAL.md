# MedKin 暖橙配色提案 / Warm orange palette

**状态：待用户审批和团队审查，尚未成为统一标准。** 版本 `2026-12-02-r2`，Refs #168 / #19。

用户已明确反馈不喜欢暖橙底上的大面积白色卡片及横向铺满的按钮。本版改为**统一暖底、透明分区、细分隔线、按内容收窄的按钮**。色值仍为候选，不把界面反馈冒称为完整配色审批。

本提案由 C1 按用户要求整理，参考用户提供的暖橙健康应用图片，以及现有 MedKin 图标中的橙色。参考图用于确定方向；以下 HEX 是明确选择的实现值，不声称是原图精确取色。

本 PR 只新增配色规范、机器可读色值、资源示例和范例图，不修改 App，也不改变已有产品行为。当前主干 `UI_DESIGN_DECISION.md` / `UI_OVERHAUL_BASELINE.md` 的深蓝品牌规则仍有效；本提案获得审批并由负责人记录决定后，再统一更新规则及共享资源。不能把本 Draft 当成已经获批。

## 看整体效果

![MedKin 暖橙色板、状态标签和登录／设置配色示意](assets/medkin-color-board.png)

图中登录和设置是**配色示意，不是真机截图，也不增加功能或规定最终布局**。文字全部是虚构示例。上方色板用于核对颜色，下方组件用于理解颜色如何搭配。

## 品牌与界面色

| Android token | HEX | 用途 |
| --- | --- | --- |
| `group33_action` | `#A74713` | 主按钮、链接、选中图标、输入框聚焦；主按钮配白字 |
| `group33_action_pressed` | `#83350D` | 主按钮按下态；保留 Material ripple / 焦点反馈 |
| `group33_brand_accent` | `#FFAB5C` | 装饰与品牌强调、小面积图形；配深色字，不能配小号白字 |
| `group33_background` | `#FFF3E8` | 页面底色，整页保持轻盈，避免大面积实心橙色 |
| `group33_surface` | `#FFFFFF` | 保留历史白色 token，供主按钮白字、图标或图片底色使用；不作为 C1 默认分区底色 |
| `group33_surface_card` | `#FFF3E8` | 候选分区表面，与暖底一致；优先使用透明分区和细分隔线，避免白色悬浮块 |
| `group33_navigation_selected` | `#FFE1C7` | 当前导航、选项或低强调区域背景，配主色图标或深色字 |
| `group33_text_primary` | `#30251F` | 标题、姓名、表单正文和关键数值 |
| `group33_text_secondary` | `#67564B` | 次级说明、日期、辅助信息；不是禁用色 |
| `group33_outline_subtle` | `#E9D9CB` | 卡片装饰边线和分隔；不能作为识别输入框的唯一线索 |
| `group33_outline_control` | `#917B6B` | 输入框、未选控件的必要边界，聚焦时改用主色 |
| `group33_disabled_background` | `#E8E0D9` | 已禁用按钮背景；必须同时保留真实 disabled 状态 |
| `group33_disabled_text` | `#756B63` | 已禁用控件文字；不能用于可操作链接或正常辅助信息 |

亮橙负责温暖的品牌感觉，深橙负责可读的操作入口；两者不能互换。暖底、透明分区、深字为主体，橙色只强调当前操作。主按钮按内容排版，不横向铺满平板；普通设置使用紧凑的文本/图标操作行。

## 状态色：保留含义，不统一刷成橙色

以下是保留现行状态类别后的候选标准色值；须与 E/C2/C3 现有映射核对后集中落地。**不改变什么情况下进入这些状态，也不增加状态。**

| 现有状态 | 前景 token / HEX | 背景 token / HEX |
| --- | --- | --- |
| Scheduled / 已计划 | `group33_scheduled` / `#59616B` | `group33_scheduled_background` / `#F0F2F4` |
| Due / 待服药 | `group33_due` / `#174A92` | `group33_due_background` / `#E8F0FC` |
| Snoozed / 已延后 | `group33_snoozed` / `#70459A` | `group33_snoozed_background` / `#F2EBF9` |
| Taken / 已服药 | `group33_success` / `#256B3D` | `group33_success_background` / `#EDF6EE` |
| Missed / 已错过 | `group33_missed` / `#41464D` | `group33_missed_background` / `#ECEDEF` |
| 警告、待确认反馈 | `group33_warning` / `#7A4B00` | `group33_warning_background` / `#FFF0CC` |
| 错误、解除关系等危险操作 | `group33_error` / `#B3261E` | `group33_required_field_background` / `#FDEEEF` |

每个状态必须有文字，必要时再配图标。不能只靠红绿区分；未知、离线、等待审批不能画成绿色成功。配对“已同意”和服药 Taken 是不同的业务状态，不能因复用成功色而合并文案或逻辑。

## 组件搭配

- **主按钮**：深橙底 + 白字，一块区域突出一个主操作，保留禁用、按下和焦点反馈。
- **次级操作**：白底 + 深橙文字 / 描边；低强调操作用文本按钮。
- **分区**：与页面一致的暖底或透明，标题 + 间距 + 细分隔线；不使用大面积白卡堆叠，不通过颜色表达不存在的业务状态。
- **表单**：暖底、必要边界用 control outline，聚焦用主色，错误用红色并显示文字。
- **底部导航**：与暖底协调，当前项用浅橙指示背景 + 深橙图标文字；其他项用辅助文字色。
- **危险操作**：红色文字或描边；不因为主品牌改为橙色而把错误也改橙色。
- **长者端与照护者端**：共用上述颜色；只在字号、密度和触控尺寸上区分，不另做一套品牌色。

## 对比度检查

按 WCAG 相对亮度公式计算，未四舍五入的值用于判定。数值详见 [contrast-report.json](contrast-report.json)。正常文字至少 4.5:1，必要控件边界至少 3:1。

| 组合 | 对比度（约） | 结论 |
| --- | --- | --- |
| 白字 / 主按钮深橙 | 5.91:1 | 正常文字可用 |
| 主文字 / 奶油橙页面 | 13.64:1 | 可用 |
| 辅助文字 / 白卡片 | 6.98:1 | 可用 |
| 主文字 / 亮橙强调 | 7.97:1 | 可用 |

亮橙上不放小号白字；浅描边只装饰，不代替必要的控件边界。计算结果不能代替 TalkBack、灰度、小屏和 200% 字体的设备检查。

## 全组怎么用

1. 审批后，由 C1 统一把 [medkin-colors.xml](medkin-colors.xml) 的值落实到共享资源并绑定 Material theme；不要让每位成员复制一份独立 palette。
2. E/C1/C2/C3 在布局中统一使用 `@color/group33_*`；Kotlin 用 `ContextCompat.getColor` / 现有资源读取方式。禁止在 feature 内另写近似的 `#FFAxxx` 或 `Color.rgb(...)`。
3. `surface_card` 计划跟随暖底；`surface` 因历史白字/图标用法保留白色。不要批量把两者互换；落地时由 C1 和 C2/E 核对各调用位置，避免白字变浅橙而降低对比度。
4. 不要覆盖整组服药状态色，也不要改 ViewModel、接口、网络、持久化、权限或时区行为。
5. 实现后逐页检查英文/简体中文、320/360dp、200% 字体、灰度与必要的 API27/API35 场景；共享颜色需要 E 无障碍视角及非作者审查。

机器可读唯一输入：[medkin-colors.json](medkin-colors.json)。[生成脚本](render_color_board.py) 从该文件生成 XML、色板和完整对比度报告，运行方式：

```powershell
python docs/ui/render_color_board.py
```

脚本需要 Pillow，只用于文档出图，不增加 App 依赖。图板默认使用 Windows 微软雅黑，其他系统可通过 `--font` / `--bold-font` 提供中文字体路径。

## 需要用户和团队确认

- 暖橙品牌方向与这一组具体 HEX 是否接受。
- 深橙主操作 / 亮橙装饰的分工是否接受。
- 与现有状态色映射核对后，是否按上述 token 集中实现。

审批前可在 C1 本地预览；不要求队友立刻改代码。本提案不代替任何真人审批，不关闭 #168 / #19。
