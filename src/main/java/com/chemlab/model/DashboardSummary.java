package com.chemlab.model;

import java.util.List;

/** Everything a role dashboard shows above the activity feed. */
public record DashboardSummary(
        List<DashboardStat> stats,
        String bannerTitle,
        String bannerDetail,
        String tone) {

    public DashboardSummary {
        stats = List.copyOf(stats);
    }
}
