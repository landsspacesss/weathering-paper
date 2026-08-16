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

	/** 长到指定 stage，只放置比当前多的块（树干长高 + 树冠增层）。 */
	public void growTo(int newStage) {
		if (newStage <= stage) {
			return;
		}
		TreeCA.Grid g = TreeCA.treeAtStage(spec, newStage, seed);
		int c = g.sx / 2;
		for (int[] b : TreeCA.collect(g, c, 1, c)) {
			if (contains(b[0], b[1], b[2])) {
				continue;
			}
			placed.add(b);
			place(x + b[0], surfaceY + 1 + b[1], z + b[2], b[3] == 2 ? trunk : leaf);
		}
		stage = newStage;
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
