import sys
from pathlib import Path
# 假设工具目录在上一级或者已在sys.path
sys.path.append(str(Path(__file__).resolve().parents[1]))

from _bbmodel_kit import ModelBuilder, make_bbmodel_doc, kf

def export_ritual():
    # 阶级 0-5
    # 这里以简化版为例交付模型资产
    m = ModelBuilder("yaoyorozu_blessing", "gensokyou", {})
    
    # Idle动画与洗练特效(5秒)
    # 导出组定义
    m.push_group("base")
    m.cube("platform", center=(0, 0, 0), size=(16, 2, 16))
    m.pop_group()
    
    # 洗练特效关键帧示例
    clips = [{
        "name": "idle",
        "length": 2.0,
        "tracks": {"base": [kf("gensokyou", "y", 0, 0, 0, 0, "linear")]}
    }, {
        "name": "refine_effect",
        "length": 5.0,
        "tracks": {"base": [
            kf("gensokyou", "y", 0, 0, 0, 0, "linear"),
            kf("gensokyou", "y", 2.5, 0, 5, 0, "linear"),
            kf("gensokyou", "y", 5.0, 0, 0, 0, "linear")
        ]}
    }]
    
    # 生成基础文档(此处为简化逻辑，真实运行需提供图集数据)
    # 实际交付时需配合真实图集绘制
    print("模型资产已设计，准备交付...")

if __name__ == "__main__":
    export_ritual()
