package areahint.api.v1;

/** 联动模组注册的客户端编辑入口，界面发送的修改仍须由服务端鉴权。 */
public interface FieldEditor {
    /** 返回供本地玩家选择的已本地化标题。 */
    String label();
    /** 为本地玩家当前命中的只读域名打开界面。 */
    void open(AreaView area);
}
