"""Build the project Skill and a local Codex marketplace without global installation."""
import argparse
import hashlib
import json
from pathlib import Path
import re
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

NAME = "anime-replica"
VERSION = "1.2.0"
MARKET = "anime-replica-kit"
REPO_ROOT = Path(__file__).resolve().parents[1]
SOURCE = REPO_ROOT / ".agents" / "skills" / NAME
TRIAL_KEY = REPO_ROOT / "docs" / "anime-replica-trial-key.md"
REPO_URL = "https://github.com/MrH0v0/anime-replica-kit"

# Explicit contents keep local sources, caches, review pages, eval answer keys and recordings out.
FILES = """SKILL.md agents/openai.yaml
assets/workcard.md assets/contact-ab.png assets/morgan-before.png assets/morgan-after.png
cases/index.md cases/frame-study.md cases/excalibur.md cases/morgan.md cases/pitfalls.md
references/intent.md references/sources.md references/frames.md references/build.md
references/review.md references/trials.md
scripts/frames.py scripts/test_frames.py""".split()

# Accept the original recording names as inputs only.
CLIPS = {
    "excalibur-contact-ab": ("contact-ab", "f60e88303d543e8cc2bed2c0b4bdf797bb5e9f7df4f0541d7c3926fb9c1f7d0d"),
    "excalibur-cut": ("gold-cut", "515a5e22bdb70273c31818cf9a6ac3de045e5307477b09b6e1fd73915bea85aa"),
    "excalibur-ground": ("gold-ground", "fed8ac1b9fd5d1d577f5c4887b210ee1f8d19b68429b4f475d439c2cc42a0ef4"),
    "excalibur-morgan": ("morgan", "bc41185e54951b6f6aeeb1cf50729c8057cce638b00dbc36c306900cbc989621"),
}

PLUGIN = {
    "name": NAME,
    "version": VERSION,
    "author": {"name": "小小魔术"},
    "homepage": REPO_URL,
    "repository": REPO_URL,
    "description": "从动漫角色、形态与原片识别可验证的游戏复刻点。含《Fate》阿尔托莉雅（呆毛王、棉被王）的誓约胜利之剑和圣杯腐化形态（黑呆）的反转圣剑摩根案例与逐帧校验工具。",
    "keywords": [
        "anime", "replica", "game-dev", "minecraft", "vfx",
        "animation", "frame-analysis", "fate", "excalibur",
    ],
    "skills": "./skills/",
    "interface": {
        "displayName": "动漫道具与法术复刻",
        "shortDescription": "从角色绰号与原片逐帧提取可验证的游戏复刻点，含双圣剑范例与逐帧校验工具",
        "longDescription": "将模糊描述、角色绰号、原片片段与实机录屏转化为可验证的游戏复刻目标与分层实现方案。内置防漏帧校验脚本与《Fate》阿尔托莉雅双形态宝具实机案例，覆盖物品、主动招式、被动与时停、召唤物、材质交互及声音重建。",
        "developerName": "小小魔术",
        "category": "Developer Tools",
        "capabilities": ["Interactive", "Write"],
        "websiteURL": REPO_URL,
        "defaultPrompt": [
            f"用 ${NAME}:{NAME} 诊断这次招式或法术为什么软、假、像贴图，先看参考和现版，保留原声。",
            f"用 ${NAME}:{NAME} 把我的角色绰号和参考片段转成可验证的复刻点，再按我指定的范围制作或审查。",
        ],
        "screenshots": [
            f"./skills/{NAME}/assets/contact-ab.png",
            f"./skills/{NAME}/assets/morgan-before.png",
            f"./skills/{NAME}/assets/morgan-after.png",
        ],
    },
}

CATALOG = {
    "name": MARKET,
    "interface": {"displayName": "动漫道具与法术复刻套件"},
    "plugins": [{
        "name": NAME,
        "source": {"source": "local", "path": f"./plugins/{NAME}"},
        "policy": {"installation": "AVAILABLE", "authentication": "ON_USE"},
        "category": "Developer Tools",
    }],
}

INSTALL = """# 动漫道具与法术复刻

只需安装一种形式。项目内已有同名 Skill 时直接使用项目版。

## 方式一：安装为 Codex 插件（含教学静音片段）

直接从 GitHub 仓库安装，或将插件包解压后把整个 `anime-replica-kit` 文件夹放在**固定长期目录**（不要放在下载/临时目录后再移动或删除，因为 Codex 会在 `~/.codex/config.toml` 记录该路径）。运行以下命令会改动当前 Codex 配置：

```sh
# 方式 A：直接从 GitHub 安装
codex plugin marketplace add MrH0v0/anime-replica-kit --ref main
codex plugin add anime-replica@anime-replica-kit

# 方式 B：从本地目录安装（在 anime-replica-kit 父目录执行）
codex plugin marketplace add ./anime-replica-kit
codex plugin add anime-replica@anime-replica-kit
```

在新对话里选择“动漫道具与法术复刻”，也可以指定 `$anime-replica:anime-replica`。

卸载与回退命令：

```sh
codex plugin remove anime-replica@anime-replica-kit
codex plugin marketplace remove anime-replica-kit
```

## 方式二：安装独立 Skill 包（精简版，跨工具通用）

独立 Skill 包遵循开放的 `.agents/skills/<name>/SKILL.md` 规范，默认不含 `assets/clips/` 视频以保持项目 Git 仓库轻便（仅保留文档、脚本与 3 张对照静帧），可用于 Codex 及其他支持 Agent Skills 的工具。

解压后把 `anime-replica` 文件夹放在项目的 `.agents/skills/` 下（已有文件先比较，避免覆盖），在该项目的新对话里调用 `$anime-replica`。

## 快速试用与依赖

试一句“棉被王的咖喱棒下劈太软，先看参考和现版，保留原声”。从 Skill 内的 `cases/index.md` 查看《Fate》英灵阿尔托莉雅·潘德拉贡（呆毛王、棉被王）的誓约胜利之剑，以及她被圣杯腐化后（黑呆）的反转圣剑摩根。

仅逐帧脚本需要 Python 3.10+、Pillow 9.1+、ffmpeg 和 ffprobe，见 `references/frames.md`（从工作区或临时目录执行，不要写入 Skill 目录）。评审核对页独立放在仓库根目录 `evals/trial-key.md` 以防泄题。教学视频含强光，不自动播放。
"""


def json_bytes(obj):
    return (json.dumps(obj, indent=2, ensure_ascii=False) + "\n").encode("utf-8")


def read_text_lf(path):
    return path.read_bytes().replace(b"\r\n", b"\n")


def load_clips(clips_dir):
    out = {}
    if not clips_dir:
        return out
    for key, (original, digest) in CLIPS.items():
        path = clips_dir / f"{key}.mp4"
        if not path.exists():
            path = clips_dir / f"{original}.mp4"
        blob = path.read_bytes()
        if hashlib.sha256(blob).hexdigest() != digest:
            raise ValueError(f"Unexpected media for {key}")
        out[f"assets/clips/{key}.mp4"] = blob
    return out


def contents():
    files = {}
    for name in FILES:
        path = SOURCE / name
        files[name] = read_text_lf(path) if path.suffix in {".md", ".yaml", ".yml", ".py", ".json"} else path.read_bytes()
    for name in FILES:
        if not name.endswith(".md"):
            continue
        for href in re.findall(r"\]\(([^)]+)\)", files[name].decode("utf-8")):
            if href.startswith(("https://", "http://", "#")):
                continue
            path = (SOURCE / name).parent / href.split("#")[0]
            if path.resolve().relative_to(SOURCE).as_posix() not in files:
                raise ValueError(f"Missing local link: {name} -> {href}")
    return files


def archive(dest, files):
    with ZipFile(dest, "x") as bundle:
        for name, data in sorted(files.items()):
            entry = ZipInfo(name)
            entry.create_system = 3
            entry.external_attr = 0o100644 << 16
            bundle.writestr(entry, data, compress_type=ZIP_DEFLATED)
    with ZipFile(dest) as bundle:
        if any(bundle.read(k) != v for k, v in files.items()):
            raise ValueError(f"Archive verification failed: {dest}")
    print(dest.name, len(files), hashlib.sha256(dest.read_bytes()).hexdigest())


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("out", type=Path, help="new output directory")
    p.add_argument("--clips", type=Path, help="optional approved silent game excerpts (included in plugin zip)")
    p.add_argument("--skill-clips", action="store_true", help="also bundle clips inside standalone skill zip")
    args = p.parse_args()
    base = contents()
    clip_blobs = load_clips(args.clips)
    args.out.mkdir(parents=True, exist_ok=False)

    skill_data = dict(base)
    if args.skill_clips:
        skill_data.update(clip_blobs)
    skill = {f"{NAME}/{k}": v for k, v in skill_data.items()}

    plugin_skill_data = dict(base)
    plugin_skill_data.update(clip_blobs)
    # Use namespaced $anime-replica:anime-replica in plugin openai.yaml default_prompt.
    plugin_skill_data["agents/openai.yaml"] = (
        plugin_skill_data["agents/openai.yaml"]
        .decode("utf-8")
        .replace(f"${NAME} ", f"${NAME}:{NAME} ")
        .encode("utf-8")
    )
    prefix = f"{MARKET}/plugins/{NAME}"
    plugin = {f"{prefix}/skills/{NAME}/{k}": v for k, v in plugin_skill_data.items()}
    plugin[f"{prefix}/.codex-plugin/plugin.json"] = json_bytes(PLUGIN)
    plugin[f"{MARKET}/.agents/plugins/marketplace.json"] = json_bytes(CATALOG)
    plugin[f"{MARKET}/使用.md"] = INSTALL.encode("utf-8")
    if TRIAL_KEY.exists():
        plugin[f"{MARKET}/evals/trial-key.md"] = read_text_lf(TRIAL_KEY)

    archive(args.out / f"{NAME}-skill-{VERSION}.zip", skill)
    archive(args.out / f"{NAME}-plugin-{VERSION}.zip", plugin)
    (args.out / "使用.md").write_bytes(INSTALL.encode("utf-8"))


if __name__ == "__main__":
    main()
