package oiandroid.input;

/** The mouse and the keys that fingers and controllers pretend to be. All places are in the game's own dots. */
public interface Mouse {
    int LEFT = 1, MIDDLE = 2, RIGHT = 3;
    int LAND = 1, TEMPLE = 2, MENU = 3, WATCH = 4, AIM = 5;

    /** What is on the screen: one of the above, or 0 for nothing yet. */
    int where();

    int wide();

    int high();

    /** It is suddenly somewhere else, without having gone there. */
    void land(float x, float y);

    /** While something is aimed, only how far it goes counts, and it may leave the screen. */
    void move(float x, float y);

    void press(int button, int clicks);

    void release(int button);

    /** Below 0 is away from you, which goes nearer to the land. */
    void wheel(float turned);

    /** c: the letter it makes, or 0 */
    void key(int code, char c, boolean down);
}
