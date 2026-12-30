#!/usr/bin/env python3
"""Turns OpenIsle's desktop source into source for Android. The engine folder itself is never changed.

usage: port.py ENGINE OUT

Every change names the text it expects. If a newer OpenIsle has other text there, this stops and says so,
instead of building something that is quietly wrong.
"""
import re
import shutil
import sys
from pathlib import Path

PACKAGES = [('java.awt.', 'oiandroid.awt.'), ('javax.swing.', 'oiandroid.swing.'), ('javax.imageio.', 'oiandroid.imageio.'),
            ('javax.sound.sampled.', 'oiandroid.sound.')]

PRECISION = 'precision highp float;\\nprecision highp int;\\nprecision highp sampler2D;\\n'

# file: [(what is there, what comes instead, how often it is there)]
EDITS = {
    'render/JmeRenderer.java': [
        # The renderer that draws into memory needs a desktop window system. Here the game's window is always used
        (re.compile(r'(?<=public static JmeRenderer start\(\) throws IOException \{\n).*?(?=\n    \}\n)', re.S),
         '        throw new IOException("there is no second one on Android");', 1),
        (re.compile(r'org\.lwjgl\.opengl\.GL\d\d\.'), 'android.opengl.GLES30.', None),
        # OpenGL ES wants to know how exact numbers have to be, and has no noperspective, which changes nothing here
        ('text(vert), "", "GLSL150"', f'text(vert), "{PRECISION}", "GLSL300"', 1),
        ('text(frag), "", "GLSL150"', f'text(frag), "{PRECISION}", "GLSL300"', 1),
        ('return new String(out.toByteArray(), StandardCharsets.UTF_8);',
         'return new String(out.toByteArray(), StandardCharsets.UTF_8).replace("noperspective ", "");', 1),
        # It can only fetch pictures as red, green, blue
        ('back.asIntBuffer().get(px, 0, Math.min(px.length, back.capacity() / 4));',
         'back.asIntBuffer().get(px, 0, Math.min(px.length, back.capacity() / 4));\n'
         '        for (int i = 0; i < px.length; i++) px[i] = px[i] & 0xFF00FF00 | px[i] >> 16 & 255 | (px[i] & 255) << 16;', 1),
    ],
    'render/JmeBrush.java': [
        ('    public void end() { flush(); }',
         '    public void end() { flush(); }\n\n'
         '    /** The graphics card has lost everything: what was painted has to be painted again. */\n'
         '    public void forget() { pad.n = 0; pad.using = null; pad.pictures.clear(); pad.before.clear(); pad.now.clear(); if (pad.sheet != null) wipe(); }', 1),
    ],
    'hand/Hand.java': [
        # A finger can touch down anywhere, but moving there must not count as swinging the hand
        ('follow(g[0], wantY, g[2], work == Work.GRIP ? 60 : 22, dt);',
         'boolean leapt = leap && dt > 0;\n'
         '        follow(g[0], wantY, g[2], leapt ? 1e6f : work == Work.GRIP ? 60 : 22, dt);\n'
         '        if (leapt) { leap = false; sway = 0; for (int i = 0; i < trail.length; i++) trail[i] = new float[4]; }', 1),
        ('    /** Where it is. */',
         '    private boolean leap;\n'
         '    /** The next time it goes straight to where it should be. */\n'
         '    public void leap() { leap = true; }\n'
         '    /** Where it is. */', 1),
    ],
    'start/Panel.java': [
        # Menus fill most of a phone's screen, so that a finger can hit what is in them
        ('protected float tall = 600, screen = 988;', 'protected float tall = 600, screen = 690;', 1),
        ('    public boolean key(int code, char c) { return false; }',
         '    public boolean key(int code, char c) { return false; }\n'
         '    /** What is being written, or null if nothing is. */\n'
         '    public String writing() { return null; }', 1),
    ],
    'start/Question.java': [
        ('    public void draw(Graphics2D to, int w, int h) {',
         '    @Override public String writing() { return typed; }\n\n    public void draw(Graphics2D to, int w, int h) {', 1),
    ],
    'start/MainMenu.java': [
        ('screen = 768;', 'screen = 520;', 1),
        ('    @Override public void press(int x, int y) {',
         '    @Override public String writing() { return asking == 4 ? typed : naming ? host.creature() : null; }\n\n'
         '    @Override public void press(int x, int y) {', 1),
    ],
    'start/Tattoos.java': [('screen = 768;', 'screen = 520;', 1)],
    'app/Main.java': [
        # Only for the command line, and some versions of Android's library declare this one differently
        ('.orElseThrow(() -> new java.io.IOException("No map called " + a[2]))', '.orElse(null)', 1),
    ],
    'app/Viewer.java': [
        ('    private static int button(MouseEvent e)',
         '    // ---- for a screen that is touched\n\n'
         '    /** What is on: 1 the land, 2 the temple, 3 a menu, 4 something to watch, 5 something to aim; 0 nothing yet. */\n'
         '    int where() { return film != null || opening != null ? 4 : panel() != null ? 3 : aiming() ? 5 : inside ? 2 : scene == null ? 0 : leading() || passes > 0 ? 4 : 1; }\n'
         '    /** What is being written, or null. */\n'
         '    String writing() { return film != null || panel() == null ? null : panel().writing(); }\n'
         '    /** A finger has touched down here. */\n'
         '    void land(int x, int y) {\n'
         '        mx = x; my = y;\n'
         '        if (hand != null) hand.leap();\n'
         '        if (choosing == 0) sketch.clear();\n'
         '        point();\n'
         '    }\n'
         '    /** For the notes, if something goes wrong. */\n'
         '    String doing() {\n'
         '        return (map == null ? "no map" : map.name) + ", on " + where() + ", creature " + library.chosen() + ", quests " + going + ", " + (stage == null || stage.line() == null ? "nobody speaks" : "speaking: " + stage.line().text) + ", " + status;\n'
         '    }\n'
         '    /** The app goes away and may not come back. */\n'
         '    void away() { if (library.setting("autosave", 1) > 0 && !(early && welcome != null)) store(99, words.get("DIALOG_AUTOSAVE")); }\n\n'
         '    private static int button(MouseEvent e)', 1),
    ],
}

# Written for Android instead, in port/overlay
REPLACED = {'app/Window.java', 'audio/JmeSpeakers.java'}


def fail(text):
    sys.exit('port.py: ' + text)


def port(name, text):
    for old, new, count in EDITS.get(name, []):
        if isinstance(old, str):
            found = text.count(old)
            text = text.replace(old, new)
        else:
            text, found = old.subn(lambda m: new, text)
        if found == 0 or count is not None and found != count:
            fail(f'{name}: expected {count or "some"} of "{old if isinstance(old, str) else old.pattern}", found {found}')
    for old, new in PACKAGES:
        text = text.replace(old, new)
    left = re.search(r'\b(java\.awt|javax\.swing|javax\.imageio|javax\.sound|org\.lwjgl|com\.jme3\.\w+\.lwjgl)\b', text)
    if left:
        fail(f'{name}: still uses {left.group()}, which Android does not have')
    return text


def main(engine, out):
    source = engine / 'src/main/java/org/openisle'
    if not source.is_dir():
        fail(f'no OpenIsle source in {engine}')
    for sub in ('java', 'resources'):
        shutil.rmtree(out / sub, ignore_errors=True)
    names = {p.relative_to(source).as_posix() for p in source.rglob('*.java')}
    missing = (REPLACED | EDITS.keys()) - names
    if missing:
        fail(f'these files are gone: {", ".join(sorted(missing))}')
    for name in sorted(names - REPLACED):
        to = out / 'java/org/openisle' / name
        to.parent.mkdir(parents=True, exist_ok=True)
        to.write_text(port(name, (source / name).read_text('utf-8')), 'utf-8')
    shutil.copytree(Path(__file__).parent / 'overlay', out / 'java', dirs_exist_ok=True)
    shutil.copytree(engine / 'src/main/resources', out / 'resources')
    print(f'Ported {len(names)} files')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        fail('usage: port.py ENGINE OUT')
    main(Path(sys.argv[1]), Path(sys.argv[2]))
