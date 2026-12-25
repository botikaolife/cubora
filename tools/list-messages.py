#!/usr/bin/env python3
"""Writes translations/en/minecraft.yml and discord.yml: every English text that players and staff can see.

Run it from the repository root after changing texts. It reads the Java source, so a text built in an unusual way can be
missing from the list; it can still be reworded.
"""
import glob
import json
import os
import re
import runpy

ROOT = "plugin/src/main/"
# What the Discord bot shows: the arguments of these calls, and every sentence in the files that talk to Discord.
DISCORD_CALLS = r"(?:\.(?:reply|sendMessage|editOriginal|setContent|setTitle|setDescription|addField|setFooter|setPlaceholder|addChoice|addOption)|\bButton\.(?:primary|secondary|success|danger|link)|\bCommands\.slash|\bnew (?:OptionData|SubcommandData|SubcommandGroupData)|\b(?:Modal|TextInput)\.create|\b(?:Label|SelectOption)\.of)\("
# Calls that name and describe the settings and modules, which Minecraft and the launcher show.
SETTING_CALLS = r"(?:(?<![\w.])(?:bool|integer|number|text|choice|module|gameplay)|\bnew ModuleDefinition)\("
NOT_SHOWN = re.compile(r"^(?:SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP|PRAGMA)\b|^[a-z0-9_.:/-]+$|://\S*$")
# Calls whose arguments are shown to someone, and the first argument that is a text.
CALLS = {r"\bMsg\.(?:ok|err|info|raw|tr)\(": 1, r"\bItems\.make\(": 1, r"\bLoreWrap\.wrap\(": 0, r"\bwrap\(": 0,
         r"\bMenu\(": 0, r"\bMenuManager\.paged\(": 0, r"\bMenuManager\.openPaged\(": 1,
         r"\bGroupMenus\.ask\(": 1, r"\bGroupMenus\.head\(": 1, r"\bGroupMenus\.confirm\(": 0,
         r"\bAnswer\.(?:done|failed)\(": 0,
         # Twists: their name and sentence, and what they and Manhunt tell everyone.
         r"\bInfo\.of\(": 1, r"\bstage\.tell\(": 0, r"\bstage\.hint\(": 1, r"(?<![\w.])(?:tell|callOff|over)\(": 0, r"(?<![\w.])(?:hint|title|text)\(p, ": 1}

# Texts that are put together where the tool can't see it.
MORE = ["{1} is turned off on this server.", "{1} could not start, so this command is unavailable. Please tell a staff member.",
        # Lines of the group and shop menus that are collected in a list first.
        "Click for more", "Officer", "In stock: {1}", "Room for: {1}", "You have {1}", "Click to teleport", "Shift-click to remove it", "Anyone can join",
        "Level {1}, {2} kills", "Members: {1} of {2}", "This server has its own sounds. Do you want to hear them?",
        # What the hub shows above its figures; the descriptions are in HubModule's list of modes.
        "In a match", "Lobby", "Survival", "Back to where you were", "All games", "Choose from everything that is open", "Islands", "Your own island in the sky", "Plots",
        "Build in creative mode", "Mines", "Dig, sell and rank up", "Factions", "Land, power and allies", "The way never ends. How far can you get?",
        "That is closed right now.", "There is no hub yet.", "The hub is protected.", "The hub is protected. /hub edit lets you build here.", "The endless parkour is closed right now.",
        "You are already on the parkour.", "The parkour is full right now. Try again in a moment.", "You can't start the parkour right now.",
        "The parkour is only for players who can't fly right now.", "Get off first.", "Your items are on their way. Try again in a moment.", "Not in this world. What waits for you stays safe.",
        "An ordinary Minecraft world with its own Nether and End", "Survival where every kill takes a heart", "Survival with only a few lives", "Flat land where everyone builds freely",
        "Creative building on a plot of your own", "Every team grows its own island in the sky", "Survival with a funny twist, such as being ten times smaller", "Kill the dragon while the others hunt you", "You are too fast for the parkour right now.", "Wait until your potion effects are over."]


def split_top(s,sep):
    out=[];d=0;i=0;cur='';q=None
    while i<len(s):
        c=s[i]
        if q:
            cur+=c
            if c=='\\': cur+=s[i+1]; i+=1
            elif c==q: q=None
        elif c in '"\'': q=c;cur+=c
        elif c in '([{': d+=1;cur+=c
        elif c in ')]}': d-=1;cur+=c
        elif d==0 and s.startswith(sep,i):
            out.append(cur);cur='';i+=len(sep);continue
        else: cur+=c
        i+=1
    out.append(cur);return [x.strip() for x in out]

def args(src,pos):
    d=0;i=pos;q=None
    while True:
        c=src[i]
        if q:
            if c=='\\': i+=1
            elif c==q:q=None
        elif c in '"\'':q=c
        elif c=='(':d+=1
        elif c==')':
            d-=1
            if d==0:return src[pos+1:i]
        i+=1
LIT=re.compile(r'^"((?:[^"\\]|\\.)*)"$')

def tern(e):
    a=split_top(e,'?')
    if len(a)<2:return None
    rest='?'.join(a[1:]); b=split_top(rest,':')
    if len(b)<2:return None
    # nested ternary: first balanced
    return a[0],b[0],':'.join(b[1:])

def strip(e):
    while e.startswith('(') and args(e,0)==e[1:-1]: e=e[1:-1].strip()
    return e

def templates(e):
    e=strip(e); res=[]
    t=tern(e)
    if t: return templates(t[1])+templates(t[2])
    parts=split_top(e,'+'); s='';n=0;lit=False
    for p in parts:
        m=LIT.match(p)
        if m: s+=m.group(1).encode('latin1','backslashreplace').decode('unicode_escape') if '\\' in m.group(1) else m.group(1);lit=True
        else:
            n+=1;s+='{%d}'%n
            for x in re.findall(r'"((?:[^"\\]|\\.)*)"',p) : 
                pass
            q=strip(p)
            if tern(q): res+=templates(q)
    if lit: res.append(s)
    return res


def texts_of(source, call, first):
    for m in re.finditer(call, source):
        for argument in split_top(args(source, m.end() - 1), ",")[first:]:
            for one in split_top(argument[8:-1], ",") if argument.startswith("List.of(") else [argument]:
                yield from templates(one)


def minecraft():
    found = dict.fromkeys(MORE)
    for path in sorted(glob.glob(ROOT + "java/**/*.java", recursive=True)):
        source = open(path, encoding="utf-8").read()
        for call, first in CALLS.items():
            found.update(dict.fromkeys(texts_of(source, call, first)))
        if "/settings/" in path.replace("\\", "/"):
            found.update(dict.fromkeys(t for t in texts_of(source, SETTING_CALLS, 1) if not NOT_SHOWN.search(t)))
    plugin = open(ROOT + "resources/plugin.yml", encoding="utf-8").read().split("\npermissions:")[0]
    for m in re.finditer(r'^    description: "(.*)"$', plugin, re.M):
        found.setdefault(m.group(1), None)
    # The features in plain words, which the game and Discord show too.
    def names(node):
        if isinstance(node, list):
            for one in node:
                names(one)
        elif isinstance(node, dict):
            for key, value in node.items():
                if not isinstance(value, str):
                    names(value)
                elif key in ("name", "text"):
                    found[value] = None
    with open("launcher/src/main/core/feature-categories.json", encoding="utf-8") as categories:
        names(json.load(categories))
    return found


def discord():
    found = {}
    literals = re.compile(r'''//[^\n]*|/\*.*?\*/|'(?:\\.|[^'\\])'|("(?:[^"\\\n]|\\.)*"(?:\s*\+\s*"(?:[^"\\\n]|\\.)*")*)''', re.S)
    for path in sorted(glob.glob(ROOT + "java/**/*.java", recursive=True)):
        source = open(path, encoding="utf-8").read()
        if "net.dv8tion" not in source:
            continue
        found.update(dict.fromkeys(texts_of(source, DISCORD_CALLS, 0)))
        # Texts handed to a helper first. Log lines are for the console, which stays English.
        source = re.sub(r"(?:getLogger\(\)|\blog(?:ger)?)\.[a-z]+\([^;]*;", ";", source)
        for m in literals.finditer(source):
            if m.group(1):
                for t in templates(m.group(1)):
                    if " " in t.strip() and not NOT_SHOWN.search(t):
                        found[t] = None
    return found


def write(name, found):
    lines = set()
    for text in found:
        text = text.encode("utf-16", "surrogatepass").decode("utf-16", "replace")  # \ud83d\udd12 is one emoji
        text = re.sub("^(\u00a7.)+", "", text.replace("\n", "\\n")).strip()
        if re.fullmatch(r"[a-z0-9_]+", text):  # a name the code uses, not a sentence
            continue
        if len(re.findall("[A-Za-z]", re.sub(r"\{\d}|\u00a7.", "", text))) >= 3 and not re.fullmatch("[A-Z_]+", text):  # not the name of an icon
            lines.add(text)
    os.makedirs("translations/en", exist_ok=True)
    with open("translations/en/" + name + ".yml", "w", encoding="utf-8") as out:
        out.write("# Made by tools/list-messages.py. Left: the English text. Right: your translation; \"\" stays English.\n")
        out.write("# {1}, {2} ... are the parts that change. See docs/TRANSLATING.md.\n")
        for t in sorted(lines, key=lambda t: (t.lower(), t)):
            out.write(json.dumps(t, ensure_ascii=False) + ': ""\n')
    print(len(lines), name, "texts")


def main():
    write("minecraft", minecraft())
    write("discord", discord())
    runpy.run_path("tools/join-texts.py", run_name="__main__")


if __name__ == "__main__":
    main()
