# 回溯法术 · ElevenLabs 音效提示词

在 Sound Effects 里每次粘贴一个英文框，按标题设置时长，关闭 Looping。下载选 WAV 48 kHz。地钟与天钟各选两个变体，九条提示词可得到十一份素材。[ElevenLabs 操作说明](https://elevenlabs.io/docs/eleven-creative/playground/sound-effects)

游戏里先松手坍塌，约 3 秒后碎钟。方块复原和黑白电波从爆鸣后的第 3 个游戏刻开始。rewind_echo 由游戏实时倒放阵内原声。

## 释放与复原

### 碎钟爆鸣 · 1.5 秒

素材名 `rewind_snap`

```text
Air is sucked through a tiny opening, then a sliver of silence. A quarter second in, a colossal bronze bell strikes once and splits mid-note. A chest-deep blow lands together with the sharp rip of tearing metal. Two broken tones bend apart. Three bronze fragments ring out at different pitches and fall quiet. One hard, clean attack.
```

挑一听就知道是巨钟碎裂的版本。理想的主重击在素材开头约 0.24 秒。

### 松手坍塌 · 2.6 秒

素材名 `rewind_release`

```text
A giant astronomical clock folds inward. A muffled counterweight drops once. The bronze rims sing like bowed metal, their ringing tails drawing backward and tightening faster and faster into one thin, high thread. The thread pinches off. Leave the last instant completely silent.
```

结尾要听得见钟音消失，给随后那一击留出空隙。

### 黑白电波复原 · 1.2 秒

素材名 `rewind_recovery`

```text
An old monochrome television catches a signal running backward. Three short swells of grainy radio static sweep from high to low, each ending in a crisp tape splice. Quiet flutter in the gaps. The interference clears and one ordinary wooden clock tick lands in real time. Close, narrow-band, dry.
```

挑三道电波之间有空隙、最后一下木摆清楚的版本，阵内现场声会同时倒放。

## 蓄力与收手

### 起手上弦 · 6.4 秒

素材名 `rewind_wind`

```text
A heavy winding key bites into an antique astronomical clock. Two close brass clicks, then three slow, uneven pulls against a deep spring. Oiled teeth rasp under the key. A faint, smooth bronze resonance gradually emerges behind the friction and hangs under tension. Intimate mechanical foley.
```

三次上弦的间隔可以长短不同，地钟与天钟会另外打拍。

### 蓄力末段绷紧 · 1.6 秒

素材名 `rewind_tension`

```text
A steel mainspring takes its final quarter turn under enormous strain. A low bowed-metal groan splits into two close pitches that beat faster against each other. The wheel slows, the creak tightens, and a felt brake catches it in tense silence.
```

在蓄力第 6.4 秒接入，尾端给落锁留位置。

### 蓄满落锁 · 1.4 秒

素材名 `rewind_ready`

```text
A thick brass bolt drops into a bronze socket on the very first instant. A low bell tone blooms from the lock, followed closely by two small, clear upper chimes. The mechanism settles. Its last overtone hangs alone. A single, unmistakable locking gesture.
```

第一下就能听出锁已合上，玩家此时可以松手。

### 地钟单拍 · 0.5 秒

素材名 `clock_tick / clock_tick_b`

```text
One isolated tick from a great wooden-cased clock. A hardwood pallet catches one brass tooth with a round, dry knock and a fine metallic edge. The wooden case gives a short hollow answer. Felt damps it immediately. One stroke surrounded by silence.
```

从这条的结果里挑两版，分别命名为 clock_tick 和 clock_tick_b。保留各自的一下起音。

### 天钟答拍 · 0.5 秒

素材名 `clock_tock / clock_tock_b`

```text
One isolated answering stroke from a suspended bronze clock bell. A leather-faced hammer draws a hollow, rounded tock from the bronze, with a single clear high overtone hanging above it. A soft damper catches the ring after a moment. One measured stroke.
```

从这条的结果里挑两版，分别命名为 clock_tock 和 clock_tock_b。选降速后仍有清楚音高的版本。

### 提前松手退簧 · 0.7 秒

素材名 `rewind_cancel`

```text
A clockmaker lets a half-wound key slip backward between gloved fingers. A short tumble of ratchet teeth descends in pitch and slows. A thumb catches the last tooth with a soft wooden clack. Close, dry, small enough to hear the leather brush the key.
```

最后一下要听出钥匙被手指接住，音量自然收小。
