package areahint.api.v1;


public final class Vertex {
    private final double x, z;

    public Vertex(double x, double z) {
        this.x = x;
        this.z = z;
    }

    public double x() { return x; }
    public double z() { return z; }
}
