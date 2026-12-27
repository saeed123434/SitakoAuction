package com.sitakoauction.model;

public enum FilterMode {
    ALL("All Listings"),
    BIN_ONLY("Buy-It-Now Only"),
    BID_ONLY("Bid Auctions Only");

    private final String label;

    FilterMode(String label) { this.label = label; }
    public String getLabel() { return label; }

    public FilterMode next() {
        FilterMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
