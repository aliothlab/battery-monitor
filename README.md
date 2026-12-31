# 电池监测

显示手机的用电、发热和电池状态的 Android App，需要 Android 17。支持 Pixel（包括 GrapheneOS）和小米，不需要 root。

- 实时的充电或耗电功率、电流和电压，机身、电池和 CPU 的温度，CPU 占用率最高的应用
- 系统是否正在限制性能
- 电池温度和电量曲线，温度最高的时段
- 任意时段各应用、系统和待机的用电比例，屏幕、相机、移动网络等的工作时间
- 充满时的电量与标称容量的比较
- 小米有 root 时：充电器的输入功率，以及分开显示的老化和系统保留的容量

App 读取系统提供的数据，不在后台运行，不联网。

## 安装

从 [Releases](https://github.com/aliothlab/battery-monitor/releases) 下载并安装 `battery-monitor.apk`。标有 Pre-release 的是预发布版，用于试用下一个版本。使用 Obtainium 更新时，默认只提示正式版。需要预发布版时，打开“包含预发行版”（Include prereleases）。

首次使用需要授权一次。有 root 时可以在 App 中授权，否则在电脑上运行：

```
adb shell 'pm grant --user 0 io.github.aliothlab.batterymonitor android.permission.DUMP && pm grant --user 0 io.github.aliothlab.batterymonitor android.permission.PACKAGE_USAGE_STATS'
```

## 数值的含义

| 名称 | 含义 |
| --- | --- |
| 耗电功率、充电功率 | 电池放出或充入的功率 |
| CPU 占用率 | 占全部核心的比例 |
| 用电比例 | 占所选时段全部用电的比例，由 App 根据手机自己的记录估算，见[设计](design.md#用电比例) |
| 待机 | 息屏时手机自身的用电 |
| 充满时的电量 | 电量计在每次充满时的读数的中位数 |
| 老化 | 电芯已经损失的容量 |
| 系统保留 | 电芯能储存、但手机没有使用的容量，通常称为“锁容” |

## 编译

需要 JDK 27 和 Android SDK：

```
gradle testDebugUnitTest lintRelease assembleRelease
```

版本号根据 Git 标签生成，需要完整的历史和标签。

各种情况的预期结果见[测试矩阵](test-plan.md)。

## 发布

正式发布前先发布预发布版，在手机上试用。版本号为将要发布的版本加上 `-beta` 和编号，如 `1.0.2-beta1`。发现问题时，修改后发布 `1.0.2-beta2`。没有问题时，在同一个提交上发布 `1.0.2`。

将发布说明写入一个 Markdown 文件，第一行为标题，如 `Battery Monitor 1.0.2 beta 1`，空一行后为正文。然后推送 `main` 和标签：

```
git push origin main
git tag -a --cleanup=whitespace -F 发布说明.md v1.0.2-beta1
git push origin v1.0.2-beta1
```

[`build.yml`](.github/workflows/build.yml) 编译、测试和签名后，将 APK 发布到 Releases 页面。

不再需要的预发布版连同标签一起删除：

```
gh release delete v1.0.2-beta1 --cleanup-tag
```

已删除的编号不再使用，否则 Obtainium 不会向装过该版本的手机提示更新。

## 许可证

[GPL-2.0-or-later](LICENSE)
