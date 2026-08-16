package dev.servercontent.weathering;

/** 分叉枝干参数（null=不分叉）。主干上部向 N 个方向伸出枝条，每枝顶一个树冠锚点。 */
public record BranchSpec(
		int startFraction, // 分叉起始高度（树干高度比例，如 2=2/3 处）
		int count,         // 枝数（等角分布）
		int length,        // 枝长（格）
		boolean horizontal,// true=水平外伸(丛林/深色橡木)，false=均匀斜上(金合欢)
		int crownLayers,   // 枝顶树冠层数
		int crownRadius) { // 枝顶树冠半径
}
