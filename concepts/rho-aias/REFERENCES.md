# 炽天覆七重圆环 · 视觉参考

## 从起光到展盾

《Unlimited Blade Works》第 17 话的展开有两个方向。正面镜头里，细金线划过暗场，紫色小环绕着光核交错。约 2.35 秒能认出同向卷起的瓣尖，约 2.75 秒花面摊开，瓣间出现向内收尖的暗缝。切到斜侧后，约 4.6 至 6.2 秒可以看到亮边领着透明弧面从花冠向来枪方向送出。时间取自带剪辑的片段。[展开片段](https://i.imgur.com/FGdp5ML.gif) · [动画官网第 17 话](https://www.fate-sn.com/ubw/story/18.html)

游戏把这段动作压在一次按住右键里。掌前先有金光和几笔绕行的紫弧。约 0.55 秒，七瓣从同一个花心开始翻卷，瓣根钉住，瓣尖绕轴转回、向外摊平。约 1.4 秒花形完整。第一层随花面起效，后六张弧面在翻瓣后段接连前移，约 2.3 秒抵达最远处。快捷栏上方的契文数签同步计数。来弹可以在张开中途被已经展开的那层截住。

背视时镜头降到人物肩线以下，近处圆润的金光与远处带白丝的花蕊分开。第一人称沿副手对准掌光，较透明的瓣腹能透见远处的来弹。瓣面的暗缝、蓝紫阴影和锯齿状粉白卷边取自玩家选定的背视图，由一张原创透明材质分配到七张各自弯曲的网格上。接触点独立发亮，一层破开后才轮到后面的一层。[游戏用瓣面材质](../../src/main/resources/assets/cleavetime/textures/effect/rho_aias_corolla.png)

<details>
<summary>游戏用瓣面的 ImageGen 提示词</summary>

输入为本页的背视基准图，输出为一张有透明通道的正面花冠。地形、玩家、来弹、近处的掌光和远处的花蕊由游戏另行绘制。

```text
Use case: background-extraction, game VFX material. Edit the supplied Rho Aias reference into the actual shield's unlit color-and-translucency plate for a 3D Minecraft renderer. Single square image, genuine transparent RGBA, orthographic FRONT view square-on, entire shield in frame. Preserve the supplied image's astonishing SCALE, ragged torn rose-magenta lobe tips, broad sheets of pink aerial silk with selective incandescent pink-white streaks, folds rolling through clear smoky periwinkle and DEEP COBALT BLUE shadow toward magenta backscatter. Paint ONE colossal united energy FLOWER with exactly SEVEN broad fan lobes: crown straight up, three down each side, centered at (.50,.50), outer radius .47. From the central hub outward a rounded broad mass swells and then curls back at each lobe's tip. Neighboring lobes overlap, nearly filling a disk; between them seven long, very narrow dark torn V cuts bite inward at the seven seams. One or two planes sweep and curl to reveal lapis blue underside. Natural asymmetry, dominant broad low-frequency bands with a few chunky triangular cut-ins and hairline high-contrast crests, almost no fine specks. Keep a gentle purple translucent region in central 1/4 radius, with layered arc-like afterimages running THROUGH it. This is a painterly 2D Japanese action animation effects cel from Fate/stay night: Unlimited Blade Works showing the material of Archer's RHO AIAS, fidelity to image 1 is essential. Full body has genuine partial transparency and the tips have actual transparent cutouts. Bare canvas outside. Remove caster, rocks, scenery, ground, warm point of light, white flower stamen, shafts, weapons, text, logos, black matte, UI, rectangular background entirely. No botanical veins, lotus stamens, solid glass petals, stained glass, geometric lines, regular concentric rings, evenly outlined vector insignia, kaleidoscopic symmetry. Color fills carry more weight than outlines. This plate is for actual compositing on the seven curved meshes, not a concept painting or a scene.
```

</details>

## 施工基准与横向剖面

采用玩家选定的第二版背视图。沿画面横向看，外缘的浅粉亮边有厚有薄，向内过渡成大块洋红和蓝紫背光。两侧的暗缝在外缘张开，往掌心方向收成尖梢。上方花瓣可以伸出画幅。近处的白金光团柔而圆，远处的白粉花蕊更小、更尖，两者之间留出能看清紫色的间隙。[基准图](ubw-rear-study-v2.png)

花冠和第一层共用一条拱线。完全展开后，沿视线从掌侧到来弹侧，基准半径处的深度从 1.19 格增到 2.69 格，中心比各自的基准边缘前凸 1.25 至 1.82 格。最外层中心在锚点前 4.51 格。七层共用花冠当下的宽度，满开时基准直径为 8.8 格，具体边界随画出的瓣尖和瓣缝起伏。新一层从前一层的花面分离，亮边沿整片瓣缘前送，箭和三叉戟也按这条轮廓判定。[七层曲面与碰撞几何](../../src/main/java/dev/cleavetime/ward/WardGeometry.java)

例如在断桥上迎着溺尸抬手。空着的副手向前托，掌前先亮，七瓣翻开，盾膜朝水面逐层送出。三叉戟从水面飞上来时先触外层，桥上位于盾后投影内的队友也受护。每次命中只消耗先碰到的那层，破层时整次伤害被挡下，白光从接触点跑过瓣面，亮片沿裂口飞离，下一层微微向施法者凹下。残瓣继续挡住正面来弹。松手时瓣面向内收回。

契文借用 *hum*（守持）和 *me*（七）。轮盘引用现有 *me* 数签，持盾时数签随实存层数递减。**界角**划出受护侧，**径脉**规定从迎击面到掌侧的先后，**量齿**计七层，**闩口**检查来向与是否仍在守持，**断楔**只断开承载这一瓣的连接。[原痕母谱](../rune-foundation/FOUNDATION.md) · [契文字典](../sky-hourglass/covenant/script.json)

## 历史离屏预览

下方历史影片展示旧版连续破层效果。现行规则每击最多破一层。影片将同一段 5 秒的施法从背面、斜侧和第一人称各播一次，每秒 60 帧。场景和人物是测试替身，花瓣、七层盾膜、场景受光与手势来自游戏代码和交付包。盾幅对照中，两版使用同一斜侧机位，垂直视野一同放宽到 60°，能完整看见上下瓣尖。[15 秒原速影片](../../docs/playtest/0.5.0/rho-aias-petals.mp4) · [盾幅修正前后](../../docs/playtest/0.5.0/rho-aias-layer-size.mp4) · [前次旋瓣节奏对照](../../docs/playtest/0.5.0/rho-aias-unfold-compare.mp4)

| 施法者背后 | 斜侧 | 第一人称 |
| --- | --- | --- |
| ![掌前暖光和白色花蕊](../../docs/playtest/0.5.0/rho-aias-petals-rear.png) | ![全幅展开的七张薄膜](../../docs/playtest/0.5.0/rho-aias-petals-side.png) | ![撑起光壁的副手与来戟](../../docs/playtest/0.5.0/rho-aias-petals-caster.png) |

## 当前曲面复验

在独立工作目录运行 `python concepts/rho-aias/capture.py --jar <当前构建的JAR> --cache <主仓库的.tools目录>`。预览中外层已剩 8 点，三叉戟抵达时仅外层破裂。三个镜头使用同一时间轴，人物、来弹和地形为离屏替身。用 `--measure-layers` 单独测量各层正交投影的亮边范围，用 `--stills --elevation 0` 检查平举。服务端用例沿视线分别射向中心和偏离中心 3.7 格处，核实同层的两个真实截停位置。[圆环 GameTest](../../src/main/java/dev/cleavetime/net/RhoAiasGameTests.java)

## 对照画面

- **展开与尺度。** 从红 A 背后看，掌前的圆形强光偏白金色，稍上方还有一道白色花纹。大片紫红光壁延伸到画外，瓣面相互遮叠，深色缺口从外缘向内收尖。画面出自《Fate/stay night [Unlimited Blade Works]》第 17 话，图源为观众发布的片段封面。[展开画面](https://pic.bstarstatic.com/ugc/97502ac4a4f177b4f6b12259e2576db3ca0c7f40.png) · [片段页面](https://www.bilibili.tv/video/2006787219) · [动画官网第 17 话](https://www.fate-sn.com/ubw/story/18.html)
- **来枪与受护侧。** 斜侧资料图里，红光从左上方压入，接触点泛白，红 A 在右侧伸手撑盾。可用它判断来袭、盾面、施法者三者的位置。此图来自观众转贴，原始发行版未核实。[斜侧画面](https://pbs.twimg.com/media/CEAogQ3VEAABUXn.jpg) · [转贴出处](https://x.com/trapezohedoron/status/594519698101776384)

## 第二版 · 按动画原帧改绘

背视图以同一张展开原帧作为内置 ImageGen 的图像输入。人物和脚下碎石改为方块造型，构图沿用原帧。看人物头顶与暖光的距离，以及画幅如何截住上方瓣缘。

| 展盾原帧 | Minecraft 同机位改绘 |
| --- | --- |
| ![红 A 背后的原作画面](https://pic.bstarstatic.com/ugc/97502ac4a4f177b4f6b12259e2576db3ca0c7f40.png) | ![方块人物立在巨大的紫红光壁下方](ubw-rear-study-v2.png) |

第一人称是根据原帧和背视改绘推演的码头场景。左手前的暖光标出施法位置，右上来戟处的白色花纹标出较远的受击位置。此图用于比较静态遮挡、光照和玩家视野。

![码头上方块左臂撑盾，三叉戟触及前方的白色花纹](minecraft-impact-v2.png)

<details>
<summary>第二版生成提示词</summary>

#### 同机位改绘

输入为上方的动画展开原帧。

```text
Image edit, a constrained same-camera VFX reference for a Minecraft Java mod. The input is the actual UBW episode 17 rear shot of EMIYA Archer projecting Rho Aias. Use the supplied pixels as the composition and the effect itself. Keep this wide frame, low camera behind the caster, and use its magic as a locked background plate. Make just one meaningful change: turn the character in the lower middle into the same white-haired, red-coated figure built as a Minecraft player with a genuinely cubic head, block arms, square boots and pixelated crimson coat/cape. Keep the pose with the braced feet and one arm extended in the direction of the throw. Give the small visible strip of dark rubble at his feet and the few airborne rock silhouettes the blocky pixel texture of Minecraft basalt/gravel. Match the lighting on those blocks and on his coat to the original flare.
All the large-scale shield shapes, their ragged silhouettes, their location, tiered silhouette shadows, overlapping rose-magenta and blue-violet slabs of transmitted light, deep internal value variations, and the original soft animation bloom must follow the reference closely and stay in the same places. Preserve especially the two distinct highlights: the round, warm ivory-gold flare at about 50% across and 35% down, and the smaller drawing of a white flared flower with irregular lateral filaments distinctly ABOVE it. The ward is enormous and vertically cropped; luminous petals and translucent curved pressure fronts occupy nearly the entire image and pass behind the caster to the ground. Preserve the original arrangement of seven petals even where their tips are beyond frame. The dark breaks curve into the masses and taper; the translucent fields have a BRIGHT BODY, soft outlines, interrupted white crests, and a cinematic exposure range. Preserve the painted shot's visual rhythm. Do not turn it into a flower emblem with seven individual outlined petals, botanical veins, a radial star, concentric sci-fi gates, a neon-line mesh or purple fire. No text, no panels, no interface. ONE cinematic frame.
```

#### 第一人称

输入依次为动画原帧和同机位改绘。

```text
Create one 16:9 Minecraft first-person VFX concept frame by changing the camera of the two supplied images. Image 1 is the real UBW shot and is the authority for the spell, its color and optics. Image 2 shows this same shot in a block environment. Move the camera INTO the defending player's eyes, on the protected side, close to the raised arm and slightly to the right of the ward's axis. The location is a Minecraft lake dock at night. This is the instant of intercepting an incoming teal Minecraft trident with Rho Aias.
Match the energy from image 1 rather than simplifiying the spell into a symbolic flower. At this great proximity the giant upper and side lobes are deliberately cropped: broad overlapping fields of lit color, torn cel-animation notches, wide translucent hot violet and carmine sheets with deep blue-violet in their shadow. Their red-lilac luminous bodies take up almost the whole view. Under the top edge, show two or three staggered silhouettes of the SAME bowed sheets in perspective; each is a wide band of transmitted light with some dark blue air between frontal planes, not repeated linework. They share the ward's seven-lobed projected shape. The ORIGINAL goes white-hot at the core and still has deep violet around it. Keep its localized overexposure and soft analog bloom. Preserve its two separate light knots, now with a small parallax offset: a near circular warm-ivory projection flare just beyond the bracing hand, and a smaller irregular white-pink blossom of pressure in the deeper frontal plane ABOVE it. The slender incoming trident is visible in real perspective through the upper right opening: its shaft trails away to the water at upper right, its three pointed prongs pointing down-left towards us just meet that distant blossom, bowing one lit sheet inward. Some torn flakes shear sideways at that contact. Keep the distance from the trident to the defending arm visible. Pose should feel like someone leaning into pressure from the other side.
First-person proof: an unmistakable simple left Minecraft block forearm enters low left and braces the near flare; a lowered small dark-brown, gold-crescent and cyan-tipped pixel staff in the right block hand stays low at the right border. No avatar viewed from behind, no other nearby person. A little oak-plank texture illuminated bright rose underfoot at the bottom, and just a sliver of dark water and stepped pixel shore through the weakest part of the ward to place the shot. Restrained scene clutter. Let the near full-frame shield, warm core, farther cold impact, and backswept flanks of petals dominate, as in the actual anime shot. Avoid an evenly spaced flat seven-leaf daisy with glowing outlines, keep the forms massive, asymmetric in perspective, layered and continuous. No target rings, glass-outline line art, grids, HUD, labels, typography, depth-of-field blur on all subjects, or framing panels.
```

#### 第一人称局部修订

输入依次为上一步第一人称图和动画原帧。

```text
A controlled revision of image one, the Minecraft first-person Rho Aias impact. Image two is the actual UBW frame and anchors the shield surfaces. Keep the first-person camera, night dock, glance of water, staff in the right corner, teal trident coming from upper right to the farther pink-white contact, and a separate warm palm light lower left. Make the luminous shield read as a wall under load as it does in image two. Around the central and left portions of image one, convert the long sweeping blur-streaks into broad rounded lobes with mass: scalloped torn ends, wide lilac-to-magenta translucent luminous interiors and patches of cool blue-violet shadow. Keep some of the rounded outer lobe silhouettes visible near the dark frame edges. The sheets are bowed gently toward the viewer at the hit. Where they overlap on the upper right, clearly separate TWO successive curved pressure surfaces with a small pocket of dark air and keep the prongs visibly arrested ON the farther surface. This must feel like an immense curved curtain of force seen from behind; the other lobes extend outside the view. Retain the energy, size, hard dark notches and selective white blow-out of the original shot. Reduce only the diameter of the warm foreground flare, leaving its central white-gold very hot, so it occupies about one sixth of frame width. The distant white flower flare at the contact should be compact with a couple of fine asymmetrical filaments.
One important Minecraft detail: the supporting empty left hand and forearm must be a SINGLE solid rectangular vanilla Minecraft player arm with a square flat end, skin-toned pixel texture at the end of a red sleeve. No separated fingers, knuckles or thumb. Leave staff, projectile and shoreline pixels as is. No text or HUD. Wide single frame.
```

</details>

## 第一版 · 盾形与层距研究

两张 PNG 均由内置 ImageGen 生成。侧视图的层距为拆形适度放大。码头、三叉戟和月牙杖是 Minecraft 场景适配。本轮仅核对静态构图。

### 盾形与层次

![左图为一顶瓣与三对侧瓣共七瓣，右图为七层弧面和红 A 的尺度参照](shield-views.png)

### 玩家一侧的受击瞬间

![持杖者面向夜间水面，青色三叉戟压住花心右上方的一层光壁，木板仍透过花瓣可见](minecraft-impact.png)

<details>
<summary>生成与修订提示词</summary>

#### 盾形

```text
Use case: stylized-concept. A landscape 3:2 animation VFX model sheet of EMIYA Archer’s Rho Aias, the Seven Rings that Cover the Burning Heavens from Fate/stay night [Unlimited Blade Works], for a Minecraft mod art team. Make it easy to study the shield itself. Two large framings on one uninterrupted matte midnight indigo ground, with breathing room between them. Left: a perfectly frontal orthographic view of a single open giant seven-petaled flower of LIGHT. Exactly seven broad paddle-shaped petals, arranged as ONE at 12 o’clock and THREE mirrored pairs below it, narrow roots, widening into round, subtly torn and feathery outer ends. Seven clear dark seams in between. Each petal is a broad luminous translucent wash of cerise and violet, irregular pale-pink highlights on portions of the rim, some blue-violet close to the edges. The petals grow out of a small brilliant pink-white stamen-like center and read as fields of projected force. No tidy botanical leaf veins, no heart shaped or pointed lotus leaves. The reference shot has enormous ragged petals and intense soft radiant color. Right: the SAME ward at the same instant seen almost exactly SIDE-ON, an explanatory view with depth spacing slightly exaggerated. Show exactly seven separated, nearly parallel, slightly convex discs of transparent rose-lilac light standing vertically, all on the SAME horizontal axis and facing the SAME way; one faint edge per layer. Dark air gaps clearly visible between layers. The last plane is the flower itself; there are seven planes total. Give a tiny cel-silhouette of white-haired Archer in a long crimson coat on the far RIGHT, one arm outstretched horizontally toward the LEFT, hand just behind the nearest shield plane; this is only scale. His body is much smaller than the ward. Delicate selective bloom, deep cool dusk in transparent negative space, subtle irregularity like a high-end hand-painted key animation plate. Full views uncropped, strong and specific. No letters, headings, numbers, captions, frame dividers, logos, HUD, magical alphabets, gold ornaments, concentric donut target or mechanical shield.
```

#### 码头构图

```text
Use case: stylized-concept. One wide 16:9 FIRST-PERSON Minecraft Java screenshot-style VFX concept frame. Real Minecraft block geometry and unfiltered 16x16 pixel-art blocks. At night on a little oak plank dock with a torch, blue dark lake, distant cubic shore and a drowned just barely visible in the water. View belongs to the defending player. The player's empty LEFT block forearm extends forward from lower left supporting an enormous Rho Aias (EMIYA Archer's seven-petaled flower shield from Fate/stay night: Unlimited Blade Works). At the bottom right edge, the lowered MAIN hand loosely holds a SMALL vanilla pixel item: a slim brown rod, gold open crescent tip and a little pale cyan glint, unobtrusive; neither player hand wields a trident. The ward blossoms in WORLD SPACE just beyond the outstretched hand, vertically facing the water, seen a little obliquely, centered slightly LEFT so that there is visible air and landscape to its right. One giant seven-lobed flower of pink-violet force, exactly ONE broad upper petal and THREE mirrored pairs, NOT a lotus. Big broad ragged rounded petals, thin soft-edged translucent body, pale rose rims only on edges catching light, white stamen-like hub. Just enough shifted parallel glass-thin ward silhouettes behind the flower to feel the depth of the magic. The frozen moment is an INCOMING vanilla Minecraft turquoise three-pronged trident flying from the DISTANT water at upper RIGHT toward the player; its long shaft recedes toward the upper right, its three tines point toward us and touch the OUTER face of the ward, never extending through to the player's hand. Offset the hit a little to the right of the flower center so the tips are readable against a dark slice of water. The first membrane bends inward (toward the camera), and a short crescent of rose-colored fragments lifts from that glowing contact. Other layers and the player's side are tranquil. In the frame we can still see the plank grain through the shield, the horizon, the drowned and the wooden dock. Night indigo and restrained torch amber make the magenta and electric violet light feel enormous; contact highlight concentrated in a small area with controlled bloom. Keep blocks clean and legible, magical effect smooth. Dramatic authentic in-engine composition, no staged third-person figure, no human fingers, text, HUD, logo, watermark, giant empty circular diagram, interface border, or pink fog over the whole scene.
```

#### 瓣缘和接触点

第一张输入为码头构图，第二张输入为盾形图。

```text
Use case: precise-object-edit. The first PNG is the exact Minecraft first-person scene to revise. The second PNG is a look reference for the broad, flame-frayed seven-petal Rho Aias silhouette and rose-to-violet colors, not another panel to add. Deliver ONE single full-bleed Minecraft action frame, same aspect and framing as image one. Keep the dock, camera, player’s two block hands, small gold-and-cyan crescent staff lowered on the right, turquoise incoming three-pronged trident, night water, and torch as they are. Make a focused VFX change to the open flower and the collision. All SEVEN wide petals share one core; their ends round and fan OUT, with uneven scalloped, torn-light edges like fluttering silk singed at the edge (use image two), never needle-point leaves. Keep dark notches between petals and let the blocky background show through vividly tinted areas of the membranes. Change the artificial white spoke-wheel in the center into a tiny intense rose-white flower with a few irregular curved filaments. At the upper-right hit position specifically, the three original prongs meet the ward from the water side and indent one outer layer into a clear shallow curved dish, with a concentrated pale-white slash just at the prong tips and a few angular petal fragments separating along the outer face. Keep the impact visually distinct from the flower’s intact central core. Bring a little of the saturated cerise/violet, painted-light energy of the second image into the petal membranes. Preserve dark navy water, do not pink-wash the whole screen; the glowing spell should make the front of the torch-side planks catch a subtle pink reflection. This is an annotated-free action keyframe; no words, layout divisions, labels or particles obscuring the source of the hit.
```

#### 七瓣校正

第一张输入为上一步修订图，第二张输入为初版码头图。

```text
Use case: precise-object-edit. The FIRST image is the target. Correct ONE counting mistake in the VFX only. There are six petals in the target because the bottom two fused. Restore precisely the original seven-petal layout shown in the SECOND Minecraft picture. The target's SINGLE bottom petal at 6 o'clock is to be replaced by TWO separate equally large broad petals, one centered at approximately 5:10 (lower right diagonal) and one centered at 6:50 (lower left diagonal). Give them individual ragged luminous rounded tips with their own outlines, and a deep visible dark V-shaped gap between them centered EXACTLY straight below the flower core at six o’clock, extending from the core all the way to the ground. The two new petals fill the same combined area and can overlap the distant dock while staying behind the player's left arm. Keep the five existing petals which point up, up-right, right-down, left-down and up-left, the bright core and the white trident impact INTACT. Final silhouette is one top petal plus three left-right pairs, exactly like the second image. Borrow ONLY the seven-lobe angular arrangement and distinct bottom split from the second image. Preserve the FIRST image's luminous magenta-violet torn light edges, terrain, both hands, small staff, trident and crescent-shaped impact fragments. Same composition and quality, no added text, arrows, labels or marks.
```

</details>
