package dev.apexbot.ai.nav;

/**
 * The movement of a jumping player, as numbers only: vanilla's own formulas, for predicting what a jump will do before it is made.
 * The bot itself never moves by these; it presses keys, and Minecraft moves it. If an update changes how players move, and the
 * test {@code ParkourGameTest.predictionsAreExact} fails, the constants here are what to look at.
 */
public final class JumpBody {
	/** What a player can do. Potions and armor change it. */
	public record Abilities(double walkSpeed, double sneakFactor, double jumpPower, double gravity, boolean slowFalling, boolean canSprint) {
		/** Without any effects. */
		public static final Abilities NORMAL = new Abilities(0.1, 0.3, 0.42, 0.08, false, true);
	}

	/** Half the width of a player. */
	static final double HALF_WIDTH = 0.3;
	static final double HEIGHT = 1.8;

	private static final double SPRINT_FACTOR = 1.3;
	private static final double SPRINT_JUMP_BOOST = 0.2;
	private static final double WALK_PUSH_IN_AIR = 0.02;
	private static final double SPRINT_PUSH_IN_AIR = 0.026;
	/** How much of a held key arrives as movement. */
	private static final double INPUT = 0.98;
	/** What is left of the speed after each tick. */
	static final double AIR_DRAG = 0.91;
	private static final double GROUND_DRAG = 0.6 * AIR_DRAG;
	private static final double FALL_DRAG = 0.98;
	private static final double SLOW_GRAVITY = 0.01;

	public double x;
	public double y;
	public double z;
	public double vx;
	public double vy;
	public double vz;
	public boolean onGround;
	/** Still slowed down by sneaking, which lasts one tick longer than the key is held. */
	public boolean sneaking;

	public JumpBody(final double x, final double y, final double z, final double vx, final double vy, final double vz, final boolean onGround) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		this.onGround = onGround;
	}

	JumpBody copy() {
		JumpBody copy = new JumpBody(this.x, this.y, this.z, this.vx, this.vy, this.vz, this.onGround);
		copy.sneaking = this.sneaking;
		return copy;
	}

	/**
	 * One tick with these keys. Does not know about blocks: stopping at the ground is up to the caller.
	 *
	 * @param directionX where the held keys lead, as a unit vector, or 0 without any
	 */
	public void tick(final Abilities abilities, final double directionX, final double directionZ, final boolean wantsSprint, final boolean jump) {
		boolean sprint = wantsSprint && !this.sneaking;
		if (jump) {
			this.vy = abilities.jumpPower;
			if (sprint) {
				this.vx += directionX * SPRINT_JUMP_BOOST;
				this.vz += directionZ * SPRINT_JUMP_BOOST;
			}
		}

		double push = (this.sneaking ? abilities.sneakFactor : 1.0) * INPUT * (this.onGround
			? abilities.walkSpeed * (sprint ? SPRINT_FACTOR : 1.0)
			: sprint ? SPRINT_PUSH_IN_AIR : WALK_PUSH_IN_AIR);
		this.sneaking = false;
		this.vx += directionX * push;
		this.vz += directionZ * push;
		this.x += this.vx;
		this.z += this.vz;
		double drag = this.onGround ? GROUND_DRAG : AIR_DRAG;
		this.vx *= drag;
		this.vz *= drag;
		if (jump || !this.onGround) {
			this.y += this.vy;
			this.vy = fall(this.vy, abilities);
			this.onGround = false;
		}
	}

	private static double fall(final double speed, final Abilities abilities) {
		double gravity = abilities.slowFalling && speed <= 0.0 ? Math.min(abilities.gravity, SLOW_GRAVITY) : abilities.gravity;
		return (speed - gravity) * FALL_DRAG;
	}

	/** How many more ticks this body moves before the one in which it comes down to a height. */
	int ticksUntil(final double height, final Abilities abilities) {
		double atY = this.y;
		double speed = this.vy;
		int ticks = 0;
		while ((speed > 0.0 || atY + speed > height) && ticks < 100) {
			atY += speed;
			speed = fall(speed, abilities);
			ticks++;
		}

		return ticks;
	}
}
