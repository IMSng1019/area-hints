# 域名跳字编辑器 · 用鼠标剪出「雾港」

长按绑定键（默认 X），打开 **设置 → 域名跳字编辑器 → 创作**。以下操作使用默认的 76 刻时间轴。示例只移动主字幕，保留副字幕的时间。画面中的“雾港”由测试世界提供，换成自己的域名也能操作。

## 1　从第 28 刻开始显示主字幕

1. 右击标尺第 20 刻的位置，点 **＋ 标记**。把金色标记拖到第 28 刻。金色手柄下方的三色条用于调整入场、停留和退场，拖它会改变整体时长。
2. 点 **剃刀** 或按 C。把指针移到主字幕片段的第 28 刻，看准切线后单击。按 V 或 Esc 回到普通选择。要切开同一时刻的所有未锁定轨道，在剃刀模式下按住 Shift 单击。
3. 在主字幕第 44 刻处右击，确认菜单顶端显示 **V1 / 2 · 44 刻**，点 **在此分割**。即使白色播放头还在第 28 刻，也会在第 44 刻分割。
4. 右击最前面的一段，选 **删除**，保留左侧空白。**波纹删除片段** 会把后面的片段提前，其他未锁定轨道也可能受到影响。

![紧凑窗口中，播放头停在第 28 刻，右键菜单指向第 44 刻](menu.png)

## 2　把后两段一起提前一刻

从主字幕左侧的空白处向右拖框，碰到第二段即可松手。检查两个片段都有金色边框，工具栏显示 **片段 × 2**。点一次 **←**，两段就从 28–44、44–76 刻变为 **27–43、43–75 刻**。副字幕仍是 0–76 刻。按 Ctrl+Z 一次可以撤销整组微移，Ctrl+Y 重做。

![两个主字幕片段一起前移一刻，副字幕和第 28 刻的标记保持原位](group.png)

- **没有空白处**　按 Shift 拖框，或按 Shift 逐个点选。重复点选可移出这一段。拖至上下边缘可翻行，也可跨视觉层与音轨选择。
- **要重复一次**　按住 Ctrl 从已选片段中间拖出副本，确认预览位置后松手。拖回原位或按 Esc 不会复制。若想接到所涉轨道的末尾，点 **复制** 或用 Ctrl+D。
- **要对齐音效**　在创作页直接拖波形中间移动，拖边缘修剪，单击进入音频页。片段两端靠近播放头、标记或其他片段边缘时会吸附，亮线标明实际对齐处。按住 Alt 拖动可临时关闭吸附。
- **要精调**　Alt+左右键移动一刻，关闭吸附后移动 1 毫秒。按住 Shift 每次移动十步。在多选工具栏点左右箭头也能微移。按 Esc 可取消拖动，松手后可用撤销。

## 3　右击关键帧设置缓动

点 **取消选区**，选中第 27–43 刻的片段，切换到 **关键帧**。在 X 行的第 32 和 38 刻分别右击，选择 **＋ 关键帧**。新点沿用该时刻的插值。要看见横移动画，可把第二点数值改为 16。右击第一点，选 **缓入缓出**，再从第 27 刻开始播放。左端点决定到下一点的曲线。

![右击第 32 刻的关键帧，可直接选线性、保持、缓入缓出、贝塞尔或弹性](keys.png)

已经选中多个关键帧时，右击选区内的点可一次改整组的插值。**联合** 页和音频的音量点也支持这组菜单。单击菜单外、再按右键或按 Esc 都只关闭菜单。点片段或关键帧后按 F1，可查看时间轴手势。

## 画面上有几层叠在一起

按住 Alt 在重叠处反复单击，依次选中指针下未锁定的图层。看到目标层的选框后，直接拖动或右击打开内容属性。Alt 单击在松手时换层，Alt 拖动仍可临时关闭吸附。

## 设计依据与适用范围

| 操作 | 打断创作的地方 | 现在的入口 |
| --- | --- | --- |
| [Premiere 剃刀](https://helpx.adobe.com/au/premiere/desktop/get-started/tour-the-workspace/tools-panel-and-options-panel.html) | 每次剪辑都要先移动播放头 | 在片段上看切线，单击分割或 Shift 单击跨轨分割 |
| [Premiere 片段选择](https://helpx.adobe.com/premiere/desktop/edit-projects/change-clip-sequence/select-clips.html) | 联动整层会带走同层其他片段 | Shift 加减片段，同层、跨层和视听混选均可整体拖动 |
| [Premiere 吸附](https://helpx.adobe.com/premiere/desktop/edit-projects/change-clip-sequence/snap-clips.html)和[标记](https://helpx.adobe.com/au/premiere/desktop/organize-media/apply-labeling/find-move-and-delete-markers.html) | 很难让片尾精确贴住播放头，移动标记要先删再加 | 两端吸附、亮线反馈、金色标记直接拖移 |
| [After Effects 关键帧插值](https://helpx.adobe.com/after-effects/desktop/animate-in-after-effects/animation-keyframes/keyframe-interpolation.html) | 为选一种曲线要反复循环按钮 | 右击目标点直接选择插值，保留原有曲线编辑器 |
| [PowerPoint 重叠对象](https://support.microsoft.com/en-us/powerpoint/select-individual-objects-on-a-slide)和[Photoshop 图层边界](https://helpx.adobe.com/photoshop/desktop/make-selections/refine-modify-selections/hover-layer-bounds-in-the-move-tool.html) | 叠放文字和装饰时，点选总是落在最上面 | 沿用左侧轨名选择，并为模组增加 Alt 单击轮选，可直接拖动下层 |

多选复制保留各片段所在轨道和相对时间。目标被锁定、缺失、绑定无效或超出容量时，整组不粘贴。只看音频时不能粘贴含视觉片段的组。**Ctrl 拖动**沿用模组画布的复制习惯，**Alt** 留给临时关闭吸附和关键帧时间拉伸。所有选择、菜单和辅助线都仅用于编辑。保存、应用和分享沿用原有工程格式。

截图来自 Fabric 1.20.4 和 26.3 客户端。可用 [gui.title-pointer](../../tools/ingame-tests/README.md) 复跑相应的鼠标操作，或查看[完整操作说明](../../README.zh-CN.md#创作画布与多轨时间轴)。
