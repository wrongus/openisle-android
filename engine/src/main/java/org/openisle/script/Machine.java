package org.openisle.script;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.openisle.format.ScriptArchive;
import org.openisle.format.ScriptArchive.Script;

/**
 * Runs the game's quest scripts from the player's own files. Many can run at once: each goes on until it has to
 * wait for something, and takes up again on the next turn. What the operations do was worked out from how the
 * scripts use them; what the scripts ask of the world is answered by Natives.
 */
public final class Machine {
    /** The world, as scripts see it. Values are taken off and put on the task's stack. */
    public interface Natives {
        /** Returns false for a request it doesn't know, which stops the script. */
        boolean call(int function, Task task);
        /** Seconds, by the clock scripts go by. */
        double now();
    }

    public final class Task {
        public final Script script;
        final Task root;
        private final float[] own;
        private final float[] stack = new float[256];
        private int top, at;
        /** Conditions being watched: where the check starts, and how full the stack was. */
        private final List<int[]> watches = new ArrayList<>();
        private int checking = -1, back;           // which watch is being checked, and where to carry on after
        private Task waitingFor;
        private final Map<Integer, Double> sleeps = new HashMap<>();
        public boolean done;

        private Task(Script s, Task root, float[] arguments) {
            script = s;
            this.root = root == null ? this : root;
            own = new float[s.own.length];
            at = s.start;
            for (int i = arguments.length - 1; i >= 0; i--) push(arguments[i]); // scripts take the first one first
        }

        public float pop() {
            if (top == 0) throw new IllegalStateException("nothing left on the stack");
            return stack[--top];
        }

        public int whole() { return Math.round(pop()); }
        public boolean yes() { return pop() != 0; }
        public float[] place() { float z = pop(), y = pop(), x = pop(); return new float[] {x, y, z}; }
        public void push(float v) { stack[top++] = v; }
        public void push(boolean v) { push(v ? 1 : 0); }
        public void push(float[] p) { push(p[0]); push(p[1]); push(p[2]); }
        private boolean resting;
        /** Goes no further this turn. */
        public void rest() { resting = true; }
        public Task root() { return root; }

        private float get(int v) { return v <= script.shared ? shared[v] : own[v - script.shared - 1]; }
        private void set(int v, float f) { if (v <= script.shared) shared[v] = f; else own[v - script.shared - 1] = f; }
    }

    private final ScriptArchive archive;
    private final Natives natives;
    private final Predicate<Script> allowed;
    public final float[] shared;
    private final List<Task> tasks = new ArrayList<>(), fresh = new ArrayList<>();
    /** The last thing that went wrong, or null. */
    public String problem;

    /** Scripts that aren't allowed are treated as having nothing to do. */
    public Machine(ScriptArchive archive, Natives natives, Predicate<Script> allowed) {
        this.archive = archive;
        this.natives = natives;
        this.allowed = allowed;
        shared = archive.first.clone();
    }

    public Task start(String name, float... arguments) {
        Script s = archive.script(name);
        if (s == null || s.parameters != arguments.length) return null;
        Task t = new Task(s, null, arguments);
        fresh.add(t);
        return t;
    }

    public void set(String variable, float v) {
        int i = archive.variable(variable);
        if (i > 0) shared[i] = v;
    }

    /** One of a list: the variables that follow the first. */
    public void set(String list, int n, float v) {
        int i = archive.variable(list);
        if (i > 0) shared[i + n] = v;
    }

    public float get(String list, int n) {
        int i = archive.variable(list);
        return i > 0 ? shared[i + n] : 0;
    }

    public float get(String variable) {
        int i = archive.variable(variable);
        return i > 0 ? shared[i] : 0;
    }

    /** The value of one of a running script's own variables, or 0. */
    public float own(String name, String variable) {
        for (Task r : tasks) for (Task t = r; t != null; t = t.waitingFor) if (!t.done && t.script.name.equals(name)) for (int i = 0; i < t.script.own.length; i++) if (t.script.own[i].equals(variable)) return t.own[i];
        return 0;
    }

    /** Changes one of a running script's own variables. */
    public void own(String name, String variable, float v) {
        for (Task r : tasks) for (Task t = r; t != null; t = t.waitingFor) if (!t.done && t.script.name.equals(name)) for (int i = 0; i < t.script.own.length; i++) if (t.script.own[i].equals(variable)) { t.own[i] = v; return; }
    }

    /** The names of a script's own variables. */
    public String[] owned(String name) { Script s = archive.script(name); return s == null ? new String[0] : s.own; }

    /** Words written in the scripts themselves. */
    public String text(int at) { return archive.text(at); }

    public boolean running(String name) {
        for (Task r : tasks) for (Task t = r; t != null; t = t.waitingFor) if (!t.done && t.script.name.equals(name)) return true;
        for (Task t : fresh) if (t.script.name.equals(name)) return true;
        return false;
    }

    /** Puts away whatever goes by a name, wherever it had got to. */
    public void halt(String names) {
        List<String> all = java.util.Arrays.asList(names.trim().split("\\s*,\\s*")); // there may be several
        for (Task t : tasks) if (all.contains(t.script.name)) t.done = true;
        fresh.removeIf(t -> all.contains(t.script.name));
    }

    public void stopAll() { tasks.clear(); fresh.clear(); }

    /** Lets every script run until it has to wait. */
    public void turn() {
        tasks.addAll(fresh);
        fresh.clear();
        for (Task t : new ArrayList<>(tasks)) if (!t.done) run(t);
        tasks.removeIf(t -> t.done);
    }

    private void run(Task t) {
        try {
            step(t);
        } catch (RuntimeException e) {
            problem = t.script.name + ", line " + line(t) + ": " + e.getMessage();
            t.done = true;
        }
    }

    private int line(Task t) {
        while (t.waitingFor != null) t = t.waitingFor;
        return archive.code[Math.min(archive.code.length - 5, Math.max(0, t.at) * 5) + 4];
    }

    /** How much of the scripts has been run: single orders, and lines. */
    public long orders, lines;
    private int spot;

    private void step(Task t) {
        if (t.waitingFor != null) {
            step(t.waitingFor);
            if (!t.waitingFor.done) return;
            t.waitingFor = null;
        }
        if (t.checking < 0 && !t.watches.isEmpty()) { // look at what is being watched before carrying on
            t.back = t.at;
            t.checking = t.watches.size() - 1;
            t.at = t.watches.get(t.checking)[0];
        }
        int[] code = archive.code;
        for (int n = 0; n < 200_000; n++) {
            int o = t.at * 5, mode = code[o + 1], type = code[o + 2], v = code[o + 3], here = t.at++;
            orders++;
            if (code[o + 4] != spot) { spot = code[o + 4]; lines++; }
            switch (code[o]) {
                case 0: t.done = true; return;
                case 1:                            // go there unless true; going back means waiting
                    if (t.pop() != 0) break;
                    t.at = v;
                    if (v <= here) return;
                    break;
                case 2:                            // a number, or a variable's value (mode 2) or its number
                    if (type == 7) t.push(mode == 2 ? t.get((int) Float.intBitsToFloat(v)) : Float.intBitsToFloat(v));
                    else if (mode == 2) t.push(t.get(v));
                    else t.push(type == 2 || type == 3 ? Float.intBitsToFloat(v) : v);
                    break;
                case 3: { float f = t.pop(); if (mode == 2) t.set(v, f); break; }
                case 4: case 6:
                    if (type == 3) {
                        float[] b = t.place(), a = t.place();
                        int s = code[o] == 4 ? 1 : -1;
                        t.push(new float[] {a[0] + s * b[0], a[1] + s * b[1], a[2] + s * b[2]});
                    } else {
                        float b = t.pop(), a = t.pop();
                        t.push(code[o] == 4 ? a + b : a - b);
                    }
                    break;
                case 5:
                    if (!natives.call(v, t)) throw new IllegalStateException("asked for something not made yet (" + v + ")");
                    if (t.resting) { t.resting = false; return; }
                    break;
                case 7: t.push(-t.pop()); break;
                case 8: { float b = t.pop(), a = t.pop(); t.push(a * b); break; }
                case 9: { float b = t.pop(), a = t.pop(); t.push(b == 0 ? 0 : a / b); break; }
                case 10: { float b = t.pop(), a = t.pop(); t.push(b == 0 ? 0 : a % b); break; }
                case 11: t.push(t.pop() == 0); break;
                case 12: { float b = t.pop(), a = t.pop(); t.push(a != 0 && b != 0); break; }
                case 13: { float b = t.pop(), a = t.pop(); t.push(a != 0 || b != 0); break; }
                case 14: { float b = t.pop(), a = t.pop(); t.push(a == b); break; }
                case 15: { float b = t.pop(), a = t.pop(); t.push(a != b); break; }
                case 16: { float b = t.pop(), a = t.pop(); t.push(a >= b); break; }
                case 17: { float b = t.pop(), a = t.pop(); t.push(a <= b); break; }
                case 18: { float b = t.pop(), a = t.pop(); t.push(a > b); break; }
                case 19: { float b = t.pop(), a = t.pop(); t.push(a < b); break; }
                case 20:
                    t.at = v;
                    if (v <= here) return;         // once round a loop is a turn's work
                    break;
                case 21: {                         // true once this many seconds have passed since first asked
                    float s = t.pop();
                    Double until = t.sleeps.get(here);
                    if (until == null) t.sleeps.put(here, natives.now() + s);
                    boolean over = until != null && natives.now() >= until;
                    if (over) t.sleeps.remove(here);
                    t.push(over);
                    break;
                }
                case 22: t.watches.add(new int[] {v, t.top}); break;
                case 23:                           // from one kind of value to another
                    if (type == 6) t.push(t.pop() != 0);
                    else if (type == 1) t.push((int) t.pop());
                    break;
                case 24: {
                    Script s = archive.script(v);
                    if (s == null) throw new IllegalStateException("no script " + v);
                    float[] a = new float[s.parameters];
                    for (int i = a.length - 1; i >= 0; i--) a[i] = t.pop();
                    if (!allowed.test(s)) break;
                    if (mode == 2) { fresh.add(new Task(s, null, a)); break; }
                    t.waitingFor = new Task(s, t.root, a);
                    step(t.waitingFor);
                    if (!t.waitingFor.done) return;
                    t.waitingFor = null;
                    break;
                }
                case 25: if (mode == 1 && !t.watches.isEmpty()) t.watches.remove(t.watches.size() - 1); break;
                case 26: case 28:                  // what was watched for has happened: leave what it interrupted
                    while (t.watches.size() > Math.max(0, t.checking)) t.top = Math.min(t.top, t.watches.remove(t.watches.size() - 1)[1]);
                    t.checking = -1;
                    t.sleeps.clear();
                    break;
                case 27:                           // it hasn't: check the next, or carry on
                    if (--t.checking >= 0) t.at = t.watches.get(t.checking)[0];
                    else t.at = t.back;
                    break;
                case 29:                           // swap the top two, or tuck a copy of the top one in further down
                    if (v == 0) {
                        float a = t.pop(), b = t.pop();
                        t.push(a);
                        t.push(b);
                    } else {
                        float a = t.stack[t.top - 1];
                        System.arraycopy(t.stack, t.top - v, t.stack, t.top - v + 1, v);
                        t.stack[t.top - v] = a;
                        t.top++;
                    }
                    break;
                case 30: t.push(t.stack[t.top - 1 - v]); break; // again, from this far down
                case 32: t.push(t.get((int) (t.stack[t.top - 1] + t.stack[t.top - 2]))); break;
                case 33: {
                    float f = t.pop();
                    int to = (int) (t.pop() + t.pop());
                    t.set(to, f);
                    break;
                }
                case 34: t.push(t.get((int) t.pop())); break; // the value at a place already worked out
                // The sums that only Creature Isle's scripts do, in degrees; what each is, and that the first three are given in degrees too, is openblack's finding (LHVM, GPL-3.0).
                case 36: t.push((float) Math.toDegrees(Math.tan(Math.toRadians(t.pop())))); break;
                case 37: t.push((float) Math.toDegrees(Math.sin(Math.toRadians(t.pop())))); break;
                case 38: t.push((float) Math.toDegrees(Math.cos(Math.toRadians(t.pop())))); break;
                case 39: t.push((float) Math.toDegrees(Math.atan(t.pop()))); break;
                case 40: t.push((float) Math.toDegrees(Math.asin(t.pop()))); break;
                case 41: t.push((float) Math.toDegrees(Math.acos(t.pop()))); break;
                case 42: { float b = t.pop(), a = t.pop(); t.push((float) Math.toDegrees(Math.atan2(a, b))); break; }
                case 43: t.push((float) Math.sqrt(t.pop())); break;
                case 44: t.push(Math.abs(t.pop())); break;
                default: throw new IllegalStateException("operation " + code[o] + " is not known");
            }
        }
        throw new IllegalStateException("went on without ever waiting");
    }
}
