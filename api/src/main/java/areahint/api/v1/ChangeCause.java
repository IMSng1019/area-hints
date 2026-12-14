package areahint.api.v1;

/** 位置事件的触发原因。只统计行走或同维度传送时筛选 {@code POSITION}。 */
public enum ChangeCause {
    INITIAL, POSITION, DIMENSION_CHANGE, RESPAWN, DATA_CHANGE, DISCONNECT
}
