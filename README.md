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

从 [Releases](https://github.com/aliothlab/battery-monitor/releases) 下载并安装 `battery-monitor.apk`。

系统不允许在设置中授予读取这些数据的权限，需要授权一次。有 root 时可以在 App 中授权，否则在电脑上运行：

```
adb shell 'pm grant --user 0 io.github.aliothlab.batterymonitor android.permission.DUMP && pm grant --user 0 io.github.aliothlab.batterymonitor android.permission.PACKAGE_USAGE_STATS'
```

国行小米还需要允许“获取应用列表”，否则不显示应用名称。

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

## 构建

需要 JDK 27 和 Android SDK：

```
gradle testDebugUnitTest lintRelease assembleRelease
```

各种情况的预期结果见[测试矩阵](test-plan.md)。

## 许可

GPL-2.0-or-later
