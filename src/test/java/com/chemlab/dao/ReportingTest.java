package com.chemlab.dao;

import com.chemlab.db.Database;
import com.chemlab.model.DashboardSummary;
import com.chemlab.model.Report;
import com.chemlab.model.User;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Exercises every report query and each role dashboard against the live database.
 * Skipped when MySQL is unreachable, because a report needs real tables to read.
 */
class ReportingTest {

    @BeforeEach
    void requireDatabase() {
        try {
            Database.testConnection();
        } catch (Exception e) {
            Assumptions.assumeTrue(false, "MySQL is not reachable; report test skipped.");
        }
    }

    @Test
    void everyReportReturnsItsColumns() throws Exception {
        LocalDate from = LocalDate.now().minusMonths(6);
        LocalDate to = LocalDate.now().plusDays(1);
        List<Report> reports = List.of(
                ReportDao.apparatusInventory(),
                ReportDao.reagentInventory(),
                ReportDao.damagedApparatus(),
                ReportDao.lowStockReagents(),
                ReportDao.expiredReagents(),
                ReportDao.requests("PENDING"),
                ReportDao.requests("APPROVED"),
                ReportDao.requests("REJECTED"),
                ReportDao.overdueLoans(),
                ReportDao.loans(from, to, null),
                ReportDao.unreturnedApparatus(),
                ReportDao.damageReports(),
                ReportDao.movementHistory(from, to),
                ReportDao.auditLog(from, to),
                ReportDao.clearances());

        for (Report report : reports) {
            assertFalse(report.columns().isEmpty(), report.title() + " has no columns");
            assertEquals(report.rowCount(), report.rows().size());
            for (List<String> row : report.rows()) {
                assertEquals(report.columns().size(), row.size(),
                        report.title() + " returned a row with the wrong width");
            }
        }
    }

    @Test
    void everyRoleHasSixDashboardStatsAndABanner() throws Exception {
        for (User user : UserDao.listAll()) {
            DashboardSummary summary = DashboardDao.summary(user);
            assertEquals(6, summary.stats().size(), "wrong card count for " + user.role());
            for (var stat : summary.stats()) {
                assertNotNull(stat.label());
                assertNotNull(stat.value());
                assertNotNull(stat.tone());
            }
            assertNotNull(summary.bannerTitle());
            assertNotNull(summary.bannerDetail());
        }
    }
}
