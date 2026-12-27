package com.sitakoauction.model;

public enum SortMode {
    NEWEST("Newest First"),
    LOWEST_PRICE("Lowest Price"),
    HIGHEST_PRICE("Highest Price"),
    ENDING_SOON("Ending Soon"),
    MOST_BIDS("Most Bids");

    private final String label;

    SortMode(String label) { this.label = label; }
    public String getLabel() { return label; }

    public SortMode next() {
        SortMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
