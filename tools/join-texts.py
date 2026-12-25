#!/usr/bin/env python3
"""Writes translations/en/all.yml: every English text of the three lists in one file, for translators.

Run it from the repository root after the lists changed (tools/list-messages.py runs it too). A translator's
translations/<code>/all.yml is read by the plugin, the bot and the launcher as it is; nothing has to be split.
"""
import json
import re

LINE = re.compile(r'^("(?:[^"\\]|\\.)*")\s*:')
HEAD = '''# Every English text of Cubora in one file. Made by tools/join-texts.py.
# Translate the right side: copy this file to translations/<your language code>/all.yml. "" stays English.
# {1}, {2} ... are the parts that change. See docs/TRANSLATING.md.
# The first line is the name of your language, written in that language, such as "Magyar".
'''


def keys(name):
    with open("translations/en/" + name + ".yml", encoding="utf-8") as file:
        return [json.loads(m.group(1)) for m in map(LINE.match, file) if m]


def main():
    every = dict.fromkeys(["@language"] + keys("launcher") + keys("minecraft") + keys("discord"))
    with open("translations/en/all.yml", "w", encoding="utf-8") as out:
        out.write(HEAD)
        for text in every:
            out.write(json.dumps(text, ensure_ascii=False) + ': ""\n')
    print(len(every), "texts in all.yml")


if __name__ == "__main__":
    main()
