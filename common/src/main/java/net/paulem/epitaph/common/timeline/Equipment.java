package net.paulem.epitaph.common.timeline;

public record Equipment(Object[] slots) {
    public static final int MAIN_HAND = 0;
    public static final int OFF_HAND = 1;
    public static final int HEAD = 2;
    public static final int CHEST = 3;
    public static final int LEGS = 4;
    public static final int FEET = 5;
    public static final int SIZE = 6;

    public Equipment() {
        this(new Object[SIZE]);
    }
}
