package dev.servercontent.weathering;

/** 树生长参数与成熟转变（纯函数）。橡树：幼苗细干(栅栏) → 长粗(橡木)。 */
public final class TreeGrowth {
	/** 橡树树高/树冠半径范围（由 seed 决定每棵不同）。 */
	public static final int MIN_HEIGHT = 5;
	public static final int MAX_HEIGHT = 7;
	public static final int MIN_RADIUS = 2;
	public static final int MAX_RADIUS = 3;
	/** 树高达到此值，树干从栅栏（幼苗）变橡木（长粗）。 */
	public static final int THICKEN_HEIGHT = 3;

	private TreeGrowth() {
	}

	/** 从 seed 决定树高。 */
	public static int height(long seed) {
		return MIN_HEIGHT + (int) (Math.abs(seed) % (MAX_HEIGHT - MIN_HEIGHT + 1));
	}

	/** 从 seed 决定树冠半径。 */
	public static int radius(long seed) {
		return MIN_RADIUS + (int) ((Math.abs(seed) >>> 7) % (MAX_RADIUS - MIN_RADIUS + 1));
	}

	/** 树干材质：当前树高 < 阈值 → 栅栏（幼苗细干）；达到 → 橡木（长粗）。 */
	public static boolean trunkIsLog(int currentHeight) {
		return currentHeight >= THICKEN_HEIGHT;
	}
}
