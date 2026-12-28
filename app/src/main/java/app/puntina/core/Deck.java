package app.puntina.core;

/** The moving parts: a platter with some weight to it, and an arm that follows the song. */
public final class Deck {
    /** Turns per minute. SLOW lets the eye follow the cover, REAL is an LP. */
    public static final float SLOW = 10f, REAL = 100f / 3f;

    /** Seconds the arm takes to travel between its rest and the record. */
    private static final float ARM_TIME = 1.5f;

    private float speed;   // 0..1 of full speed
    private float angle;   // radians, clockwise
    private float travel;  // 0 = on its rest, 1 = over the record
    private float groove;  // 0 = first groove, 1 = last
    private float rpm = SLOW;

    public void setRpm(float rpm) {
        this.rpm = rpm;
    }

    /** Skips the start-up: used when the screen lights up in the middle of a song. */
    public void settle(boolean playing, float progress) {
        speed = playing ? 1 : 0;
        travel = playing ? 1 : 0;
        groove = Palette.clamp(progress, 0, 1);
    }

    /** @param progress how far into the song, 0..1 */
    public void step(float dt, boolean playing, float progress) {
        dt = Palette.clamp(dt, 0, 0.25f);
        float target = playing ? 1 : 0;
        // A motor starts firmly, a platter runs down slowly.
        speed += (target - speed) * (1 - (float) Math.exp(-dt * (playing ? 2.6f : 1.5f)));
        if (Math.abs(target - speed) < 0.004f) speed = target;
        angle += speed * rpm / 60f * 2 * (float) Math.PI * dt;
        angle %= 2 * (float) Math.PI;
        float move = dt / ARM_TIME;
        travel = playing ? Math.min(1, travel + move) : Math.max(0, travel - move);
        // After a new song or a seek the arm glides instead of jumping.
        groove += (Palette.clamp(progress, 0, 1) - groove) * (1 - (float) Math.exp(-dt * 3f));
    }

    public float angle() {
        return angle;
    }

    public float groove() {
        return groove;
    }

    public float travel() {
        return travel * travel * (3 - 2 * travel);
    }

    /** True when nothing on the deck moves any more, so nothing needs drawing. */
    public boolean still() {
        return speed == 0 && travel == 0;
    }
}
