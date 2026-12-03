"""Build the project Skill and a local Codex marketplace without global installation."""
import argparse
import hashlib
import json
from pathlib import Path
import re
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

NAME = "anime-replica"
VERSION = "1.0.0"
MARKET = "anime-replica-kit"
SOURCE = Path(__file__).resolve().parents[1] / ".agents" / "skills" / NAME

# Explicit contents keep local sources, caches, review pages and recordings out.
FILES = """SKILL.md agents/openai.yaml
assets/workcard.md assets/contact-ab.png assets/morgan-before.png assets/morgan-after.png
cases/index.md cases/frame-study.md cases/excalibur.md cases/morgan.md cases/pitfalls.md
references/intent.md references/sources.md references/frames.md references/build.md
references/review.md references/trials.md references/trial-key.md
scripts/frames.py scripts/test_frames.py""".split()
CLIPS = {
    "contact-ab": "f60e88303d543e8cc2bed2c0b4bdf797bb5e9f7df4f0541d7c3926fb9c1f7d0d",
    "gold-cut": "515a5e22bdb70273c31818cf9a6ac3de045e5307477b09b6e1fd73915bea85aa",
    "gold-ground": "fed8ac1b9fd5d1d577f5c4887b210ee1f8d19b68429b4f475d439c2cc42a0ef4",
    "morgan": "bc41185e54951b6f6aeeb1cf50729c8057cce638b00dbc36c306900cbc989621",
}
PLUGIN = {
    "name": NAME, "version": VERSION, "author": {"name": "小小魔术"},
    "description": "从动漫参考提取可验证的游戏复刻点，含双圣剑案例和逐帧工具。",
    "skills": "./skills/",
    "interface": {"displayName": "动漫道具与法术复刻"}
}
CATALOG = {
    "name": MARKET, "interface": {"displayName": "小小魔术 · 动漫复刻"},
    "plugins": [{"name": NAME, "source": {"source": "local", "path": f"./plugins/{NAME}"},
                 "policy": {"installation": "AVAILABLE", "authentication": "ON_INSTALL"},
                 "category": "Developer Tools"}]
}
INSTALL = """# 动漫道具与法术复刻

只需安装一种形式。项目内已有同名 Skill 时直接使用项目版。

独立 Skill 包解压后，把 anime-replica 文件夹放在项目的 .agents/skills/ 下。
在该项目的新对话里调用 `$anime-replica`。已有文件先比较，避免覆盖。

插件包解压后保留整个 anime-replica-kit 文件夹。在其父目录运行以下命令，会改动当前 Codex 配置。

```sh
codex plugin marketplace add ./anime-replica-kit
codex plugin add anime-replica@anime-replica-kit
```

在新对话里选择“动漫道具与法术复刻”，也可以指定 `$anime-replica:anime-replica`。

试一句“用动漫复刻 Skill 诊断这次挥砍为什么软，先看参考和现版，保留原声”。从 Skill 内的 cases/index.md 查看双剑样例。仅逐帧脚本需要 Python、Pillow、ffmpeg 和 ffprobe，见 references/frames.md。教学视频含强光，不自动播放。
"""


def json_bytes(obj):
    return (json.dumps(obj, indent=2, ensure_ascii=False) + "\n").encode()


def contents(clips):
    files = {name: (SOURCE/name).read_bytes() for name in FILES}
    for name in FILES:
        if not name.endswith(".md"):
            continue
        for href in re.findall(r"\]\(([^)]+)\)", files[name].decode()):
            if href.startswith(("https://", "#")):
                continue
            path = (SOURCE/name).parent / href.split("#")[0]
            if path.resolve().relative_to(SOURCE).as_posix() not in files:
                raise ValueError(f"Missing local link: {name} -> {href}")
    if clips:
        for key, digest in CLIPS.items():
            blob = (clips/f"{key}.mp4").read_bytes()
            if hashlib.sha256(blob).hexdigest() != digest:
                raise ValueError(f"Unexpected media for {key}")
            files[f"assets/clips/{key}.mp4"] = blob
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
    p.add_argument("--clips", type=Path, help="optional approved silent game excerpts")
    args = p.parse_args()
    data = contents(args.clips)
    args.out.mkdir(parents=True, exist_ok=False)
    skill = {f"{NAME}/{k}": v for k, v in data.items()}
    prefix = f"{MARKET}/plugins/{NAME}"
    plugin = {f"{prefix}/skills/{k}": v for k, v in skill.items()}
    plugin[f"{prefix}/.codex-plugin/plugin.json"] = json_bytes(PLUGIN)
    plugin[f"{MARKET}/.agents/plugins/marketplace.json"] = json_bytes(CATALOG)
    plugin[f"{MARKET}/使用.md"] = INSTALL.encode()
    archive(args.out/f"{NAME}-skill-{VERSION}.zip", skill)
    archive(args.out/f"{NAME}-plugin-{VERSION}.zip", plugin)
    (args.out/"使用.md").write_bytes(INSTALL.encode())


if __name__ == "__main__":
    main()
