package areahint.api.internal;


public final class Position {
    final Object player;
    final String dimension;
    final double x, y, z;

    public Position(Object player, String dimension, double x, double y, double z) {
        this.player = player;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    boolean samePoint(Position other) {
        return x == other.x && y == other.y && z == other.z && dimension.equals(other.dimension);
    }
}
