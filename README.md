# 影调相机 · 开源基础版

一个可编译、可运行的 Android 相机基础工程：完整的 Camera2 相机界面与拍照流程、比例取景、变焦/对焦/闪光灯/曝光、液态玻璃 UI、静默批处理队列、GCam 风格水印框、RAW 捕获。

> **这是基础框架，不含滤镜算法。** 品牌影调（徕卡/蔡司/哈苏/阿莱/理光）、129³ 3D LUT、AI 场景识别模型、super-res 引擎、训练器与防篡改加固**均未开放**——这些位置以「占位桩」保留完整接口，供你接入自己的算法。

> **关于算法开源：** 画质算法、129³ 3D LUT、五阶段管线、AI 场景识别与 ncnn 超清已在独立仓库 [**shadowtone-camera-algorithms**](https://github.com/2983065628-sudo/shadowtone-camera-algorithms) 开源（含完整算法实现与训练工具，不含模型二进制）。把该仓库的同名算法类覆盖到本仓库的占位桩即可得到功能完整的工程。本仓库仅提供可编译的相机框架与算法接入桩。

- 包名：`com.shadowtone.camera`
- 最低系统：**Android 7.0（API 24）**
- 版本：`1.0-opensource`
- 许可证：[Apache License 2.0](LICENSE)

---

## 一、能做什么 / 不含什么

| 能力 | 状态 |
|---|---|
| Camera2 预览 / 拍照 / 前后摄切换 | ✅ 完整可用 |
| 各比例取景框（4:3 / 16:9 / 1:1 / 全屏等） | ✅ 完整可用（标准等比实现） |
| 变焦环 / 对焦 / 闪光灯 / 曝光补偿 EV | ✅ 完整可用 |
| 设置页 / 液态玻璃 UI / 横竖屏适配 | ✅ 完整可用 |
| 静默连拍批处理队列 | ✅ 框架可用（算法为桩） |
| GCam 风格水印框（参数烧录 / 自定义标） | ✅ 完整可用 |
| RAW 捕获 / 输出格式（JPEG/PNG/RAW） | ✅ 完整可用 |
| 品牌滤镜 / 129³ LUT / 四步画质算法 | ⬜ 占位桩，待实现 |
| AI 场景识别 / ncnn 超清 / native 融合 | ⬜ 占位桩，待实现 |

---

## 二、目录结构

```
.
├── AndroidManifest.xml          组件声明与权限
├── build.sh                     一键构建（无需 NDK / 无 LUT / 无模型）
├── LICENSE                      Apache-2.0
├── src/com/shadowtone/camera/
│   ├── MainActivity.java         主界面 + 拍照 + 处理评审流程
│   ├── CameraEngine.java         Camera2 封装（比例矩阵在这里）
│   ├── Settings.java / SettingsActivity.java   设置
│   ├── Glass*.java / LiquidGlassDrawable.java  液态玻璃 UI
│   ├── GcWatermark.java          水印框
│   ├── SilentQueue.java          静默批处理队列
│   ├── RawCapture.java           RAW 捕获
│   ├── PhotoPipeline.java        五阶段管线【框架保留，算法走桩】
│   ├── Recipe.java / LookAlgo.java / StyleSignature.java   滤镜数据结构
│   └── <占位桩>.java             见下节
├── res/                         布局 / drawable / values
└── assets/                      滤镜资源目录（LUT / 模型请自行放入）
```

---

## 三、占位桩清单（你要填充的地方）

这些类的**公开方法签名与完整版一致**，只是方法体返回中性结果（Bitmap 原样返回、数字返回中性值）。按同名同签名替换实现即可，界面与管线无需改动。

| 文件 | 桩行为 | 你要实现什么 |
|---|---|---|
| `BrandFilter.java` | 接口 | 实现 `apply()` 返回你的滤镜结果，`signature()` 声明风格 |
| `LeicaFilter.java` / `GenericFilter.java` | `apply` 原样返回 | 逐像素调色算法 |
| `ImagePipeline.java` | `apply` 原样返回 | 调色主管线（社区滤镜主入口） |
| `ColorScience.java` | 保留通用色彩数学 | 可直接使用，也可替换 |
| `SceneTune.java` | `applicable` = false | 场景精调 |
| `ToneCore.java` / `ToneEngine.java` | 空实现 / 原样返回 | 色调曲线、解析力增强 |
| `OpticalEngine.java` | 原样返回 | 光学补偿（曝光 / WB / 高光） |
| `PhotoValidator.java` | 原样返回 | 照片校验 |
| `LutEngine.java` / `CommonLutEngine.java` | 加载返回 null | 3D LUT 加载与三线性查表 |
| `SuperRes.java` / `NcnnEngine.java` / `NativeImage.java` | 不可用 / 原样返回 | 超清、native 融合 |
| `SceneRecognizer.java` | 恒返回未知场景 | AI 场景分类 |
| `IntegrityCheck.java` | 恒通过 | 签名自校验（可选） |

---

## 四、快速上手：接入自己的滤镜

1. **最简单**：在 `ImagePipeline.apply(Context, Bitmap, Recipe)` 里写调色逻辑，返回处理后的 Bitmap。管线阶段③会自动调用它。
2. **多滤镜**：在 `Recipe.java` 按现有常量格式加配方；在 `BrandFilterFactory.get()` 里按 `filterEngine` 分发到你的 `BrandFilter` 实现。
3. **要 LUT**：把 `.lut` 放进 `assets/`，在 `LutEngine.load()` / `CommonLutEngine.load()` 里实现解析与三线性查表。
4. **要 AI 场景**：在 `SceneRecognizer` 接入分类模型，返回 `SCENE_*` 常量即可，管线据 `scene` 做二次调校。

管线调用链在 `PhotoPipeline.process()`，五阶段顺序为 ①超清 → ②光学 → ③滤镜 → ④细节 → ⑤校验，每阶段失败自动降级，不会崩。

---

## 五、构建

需要 JDK 8+ 与 Android SDK（build-tools + platform android-33）。

```bash
# 方式一：设置 SDK 路径
export ANDROID_HOME=/path/to/android-sdk
bash build.sh

# 方式二：脚本默认读 /opt/android-sdk
bash build.sh
```

产出 `影调相机_开源基础版.apk`（约 600KB），可直接安装调试。

- 构建**不需要** NDK、LUT、模型。
- 签名用脚本自动生成的**示例密钥** `example.jks`（密码 `example123`），仅用于本地调试。
- **正式发布前务必换成你自己的密钥**：删除 `example.jks`，修改 `build.sh` 里的 keystore 路径和密码。示例密钥任何人都能用，不能用于正式发布。

---

## 六、商标与资源说明

- 本工程的品牌名（徕卡/蔡司/哈苏/阿莱/理光）仅作为**影调风格分类的内部名称**保留，不代表与相关商标持有人有任何关联或授权。
- `res/drawable-nodpi/` 下的分类图标为**中性抽象光圈图形**，由本项目绘制，不含任何真实品牌 logo。
- 应用名「影调相机」及作者信息不在本开源基础工程内声明，二次开发者请自行遵守相关商标法规。
- 官网演示用的效果对比图源自免费图库（Lorem Picsum / Unsplash），不属于本仓库。

---

## 七、免责声明

本工程为学习与二次开发用途，按「现状」提供，不含任何明示或暗示担保。使用本工程产生的任何后果由使用者自行承担。详见 [LICENSE](LICENSE)。
