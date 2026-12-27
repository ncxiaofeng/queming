# 雀鸣 R8 压缩与混淆规则：纯原生 Kotlin 应用，显式保留关键入口、自定义 View 与断点数据类。

# 关键 Activity / Service 入口（Manifest 声明与系统回调）
-keep class com.ncxiaofeng.queming.MainActivity { *; }
-keep class com.ncxiaofeng.queming.NetKeepAliveService { *; }

# 自定义 View 子类（国风牌面、头像、徽标、特效等均由代码直接实例化）
-keep class com.ncxiaofeng.queming.** extends android.view.View { *; }

# 断点存档数据类与纯 Kotlin 编解码器
-keep class com.ncxiaofeng.queming.SessionCheckpoint { *; }
-keep class com.ncxiaofeng.queming.SessionCheckpointCodec { *; }
-keep class com.ncxiaofeng.queming.**Checkpoint { *; }

# 设置中心与双源检查更新数据模型
-keep class com.ncxiaofeng.queming.SettingsStore { *; }
-keep class com.ncxiaofeng.queming.UpdateChecker { *; }
-keep class com.ncxiaofeng.queming.UpdateChecker$UpdateResult { *; }
-keep class com.ncxiaofeng.queming.UpdateChecker$UpdateResult$** { *; }
-keep class com.ncxiaofeng.queming.UpdateVersionParser { *; }
-keep class com.ncxiaofeng.queming.UpdateVersionParser$ReleaseInfo { *; }

# 保留泛型签名、注解与内部类元信息
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*

# 保留 Kotlin 元数据与协程/标准库必要属性
-keepattributes RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations
-dontnote kotlin.**
