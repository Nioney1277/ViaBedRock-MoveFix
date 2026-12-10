# MoveFix 8：普通基岩皮肤与披风

版本：`26.3-bedrock-vfp-movefix8`。新增服务器皮肤接收与 Java 人物／玩家列表显示入口，沿用第 7 版物理与界面。

本次定向验证（Termux Android aarch64，OpenJDK 25）：
- 编译 runtime、client、tools；准备内置转换器时 18 项原有兼容转换全部命中，客户端 17 个补丁目标匹配。
- `BedrockSkinTest`：构造协议 2225 入站皮肤数据，经上游 `BedrockTypes.SKIN.read` 解码；检查 64、128、256、512 尺寸、ARGB 保留、细臂、旧布局左右肢体镜像、披风补齐、无披风更新和不支持模型回退。
- 检查无效像素长度、尺寸边界、按 UUID 合并更新、旧连接隔离、每批上限、256 玩家及 32 MiB 待处理像素上限，以及从后端连接映射当前前端会话。
- `RuntimeSmokeTest routing` 使用 `-Xverify:all` 加载新增皮肤类和 17 个补丁目标；确认实际运行时注册了皮肤 provider，JDK 像素数组可跨隔离类加载器传递，Java 会话保留原皮肤入口。
- 同一测试访问真实本地 HTTP `/v1/join` 验证 NetherNet 状态查询和未创建游戏桥接连接；不使用账号。
- 对比第 7、8 版的 `net/minecraft/` 类，只有 Minecraft.tick、PlayerInfo.getSkin、AbstractClientPlayer.getSkin 所在的三个类变化。物理与界面类保持一致，因此没有重跑原有物理全量测试。

上游皮肤写入器保留旧出站布局，与当前入站读取布局不同；入站测试使用协议 2225 字段编码，不将旧写入器的输出当作服务器报文。没有修改原有登录皮肤上传行为。

未验证：Windows PCL2 实际启动、GPU 纹理上传／人物／第一人称手臂／披风画面、真实基岩服务器皮肤更新及微软登录。没有声称完成实机显示测试。不支持角色创建器或商店自定义三维模型，不提供衣橱同步、本地皮肤选择或上传。

以下为保留的此前验证记录：

# MoveFix 7 定向验证

版本：`26.3-bedrock-vfp-movefix7`。本次仅增加本地玩家的 Java 实体挤碰速度过滤，沿用 MoveFix 6 的界面和其他物理实现。

本次检查：
- OpenJDK 25 编译客户端；补丁布局必须命中 `Entity.push(Entity)` 内的两个速度写入点。
- 对比第 6 版与第 7 版的 Entity 字节码，确认仅实体挤碰方法新增过滤；`push(double,double,double)` 等其他方法保持一致。
- 使用 `-Xverify:all` 加载补丁类和新过滤器；设置／协议独立性检查通过。
- 未重跑数值物理全量测试；本次没有改变运动公式。尚未在 Windows PCL2／实际服务器中实测实体挤碰。

过滤条件为实际本地玩家且当前连接启用了 MoveFix。其他实体的速度计算、关闭时的原版路径、攻击击退、爆炸和服务器速度包均保留。它不会阻止 Java 服务端主动下发位置或速度纠正。

以下为沿用的第 6 版验证记录：

# MoveFix 6 定向验证

版本：`26.3-bedrock-vfp-movefix6`。保留 ViaFabricPlus 界面、统一服务器地址和双协议入口；新增特殊玩家与船／马运动适配。

- 在 Termux Android aarch64 上使用 OpenJDK 25 编译。
- 以官方 26.3 JAR 为输入，15 个补丁目标匹配；使用 `-Xverify:all` 加载补丁类、界面和新适配器。
- `compare_special.py` 使用本地 Navro `88715c790f234dc981b0bd37250806e0f404bf80` 的原始函数对照 2,000 组固定随机场景：鞘翅、烟花、激流、游泳／熔岩攀爬、船桨连续状态／浮力、马输入／转向／跳跃结果逐位一致。
- MoveFixTest、CollisionTest、EndpointTest 检查原有设置独立性、地址处理、碰撞和台阶边界，以及 Java 自定义阻力为零／关闭阻力时仍保留重力的行为。
- RuntimeSmokeTest 的 routing 分支访问真实本地 HTTP `/v1/join`，检查 NetherNet MOTD／协议／人数及未创建游戏连接；不需要账号。

没有重跑全量测试。未验证 Windows PCL2 渲染和实际启动、Xbox 登录、真实 Java／基岩世界的运行时运动。

数值对照只验证相同输入下的数学结果。世界流体状态、实体元数据、骑乘状态和服务端纠正仍由 Java／ViaBedrock 提供；自定义浮力、其他载具、完整网络 tick 回滚、动态方块和玩家穿透恢复尚未完整移植。创造飞行保留 Java 能力输入语义。请勿将此实验集成描述成原生基岩引擎完全复刻。
