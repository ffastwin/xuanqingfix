本项目编译需要一个第三方模组 jar 作为 compileOnly 依赖：

    xuanqing-<版本>-forge-1.20.1.jar

由于该模组为收费模组，其本体不随本项目分发。请自行获取后放入本目录，
文件名保持原样即可，build.gradle 会自动扫描 libs/*.jar。

该依赖仅用于编译期解析注入目标类，不会被打包进本模组的 jar 中。