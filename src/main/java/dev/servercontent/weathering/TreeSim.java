package dev.servercontent.weathering;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

/** 动态生长模拟：一棵树从幼苗一步步长到成熟，增量放置新增方块（不重摆，不闪烁）。 */
public final class TreeSim {
	private final World world;
	private final TreeSpec spec;
	private final long seed;
	private final int x, surfaceY, z;
	private final Material trunk, leaf;
	private final List<int[]> placed = new ArrayList<>();
	private int stage;

	public TreeSim(World world, int x, int z, TreeSpec spec, long seed, int surfaceY) {
		this.world = world;
		this.x = x;
		this.z = z;
		this.spec = spec;
		this.seed = seed;
		this.surfaceY = surfaceY;
		this.trunk = Material.matchMaterial(spec.trunkMaterial());
		this.leaf = Material.matchMaterial(spec.leafMaterial());
		this.stage = 0;
	}

	public int stage() {
		return stage;
	}

	/** 长到指定 stage：把树精确同步到 treeAtStage(newStage) 的形态（该加的加、该删的删）。
	 *  CA 已按树冠厚度裁剪，这里只负责让世界方块与目标树一致，旧叶不残留。 */
	public void growTo(int newStage) {
		if (newStage <= stage) {
			return;
		}
		TreeCA.Grid g = TreeCA.treeAtStage(spec, newStage, seed);
		int c = g.sx / 2;
		List<int[]> target = TreeCA.collect(g, c, 1, c);
		// 移除已放置但目标树不再有的块（旧树干/旧叶）
		List<int[]> removed = new ArrayList<>();
		for (int[] p : placed) {
			if (!targetHas(target, p[0], p[1], p[2])) {
				world.getBlockAt(x + p[0], surfaceY + 1 + p[1], z + p[2]).setType(Material.AIR);
				removed.add(p);
			}
		}
		placed.removeAll(removed);
		// 放置目标树中有、但尚未放置的块
		for (int[] b : target) {
			if (contains(b[0], b[1], b[2])) {
				continue;
			}
			placed.add(b);
			place(x + b[0], surfaceY + 1 + b[1], z + b[2], b[3] == 2 ? trunk : leaf);
		}
		stage = newStage;
	}

	private boolean targetHas(List<int[]> target, int dx, int dy, int dz) {
		for (int[] b : target) {
			if (b[0] == dx && b[1] == dy && b[2] == dz) {
				return true;
			}
		}
		return false;
	}

	private boolean contains(int dx, int dy, int dz) {
		for (int[] p : placed) {
			if (p[0] == dx && p[1] == dy && p[2] == dz) {
				return true;
			}
		}
		return false;
	}

	private void place(int wx, int wy, int wz, Material mat) {
		Block b = world.getBlockAt(wx, wy, wz);
		b.setType(mat);
		if (mat == leaf && b.getBlockData() instanceof org.bukkit.block.data.type.Leaves leaves) {
			leaves.setPersistent(true); // 不腐烂，生长过程叶子不消失
			b.setBlockData(leaves, false);
		}
	}
}
