package com.chemlab.model;

/** One headline number on a role dashboard. Tone is brand, info, warning, danger or success. */
public record DashboardStat(String label, String value, String hint, String tone) {
}
