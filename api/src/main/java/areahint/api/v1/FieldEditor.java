package areahint.api.v1;

// 客户端联动入口，控件自行处理本地化和界面，不能凭此直接写入服务端域名。
public interface FieldEditor {
    String label();
    void open(AreaView area);
}
