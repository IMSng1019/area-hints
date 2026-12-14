package areahint.api.v1;


public final class Bounds {
    private final double minX, minZ, maxX, maxZ;

    public Bounds(double minX, double minZ, double maxX, double maxZ) {
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxZ = maxZ;
    }

    public double minX() { return minX; }
    public double minZ() { return minZ; }
    public double maxX() { return maxX; }
    public double maxZ() { return maxZ; }
}
