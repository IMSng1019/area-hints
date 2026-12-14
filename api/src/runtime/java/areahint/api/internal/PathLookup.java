package areahint.api.internal;


// 加载器适配层返回实际命中的记录下标，避免同名域名相互覆盖。
public interface PathLookup {
    int[] locate(double x, double y, double z);
}
