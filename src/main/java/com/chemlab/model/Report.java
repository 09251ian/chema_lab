package com.chemlab.model;

import java.util.List;

/** A tabular report built from live database rows. */
public record Report(String title, List<String> columns, List<List<String>> rows) {

    public Report {
        columns = List.copyOf(columns);
        rows = List.copyOf(rows);
    }

    public int rowCount() {
        return rows.size();
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }
}
