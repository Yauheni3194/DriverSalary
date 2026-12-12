package by.kovalevskiy.driversalary.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.data.entity.Trip;

public class SalaryService {

    private final AppDao dao;

    public SalaryService(AppDao dao) {
        this.dao = dao;
    }

    public static class SalaryBreakdown {
        public String month;
        public int tripsCount;
        public int totalDistance;
        public long totalBelarusDays;
        public long totalRussiaDays;
        public long paidIdleDays;

        public long distancePayKopecks;
        public long belarusPayKopecks;
        public long russiaPayKopecks;
        public long idlePayKopecks;
        public long receiptsPayKopecks;
        public long totalKopecks;
    }

    public SalaryBreakdown calculatePreview(
            String yearMonth,
            long tariffPerKmKopecks,
            long belarusDailyKopecks,
            long russiaDailyKopecks,
            long idleDailyKopecks
    ) throws IllegalStateException {

        Trip activeTrip = dao.getActiveTrip();
        if (activeTrip != null && activeTrip.startDate != null && activeTrip.startDate.length() >= 7) {
            YearMonth activeStartMonth = YearMonth.parse(activeTrip.startDate.substring(0, 7));
            YearMonth targetMonth = YearMonth.parse(yearMonth);

            if (!targetMonth.isBefore(activeStartMonth)) {
                throw new IllegalStateException(
                        "Невозможно рассчитать зарплату за " + yearMonth + ":\n" +
                                "у вас есть незавершённый рейс №" + activeTrip.id + " (старт " + activeTrip.startDate + ").\n\n" +
                                "Сначала завершите этот рейс во вкладке «Рейсы»."
                );
            }
        }

        List<Trip> trips = dao.getCompletedTripsByMonth(yearMonth);
        List<Receipt> receipts = dao.getReceiptsByTripMonth(yearMonth);

        SalaryBreakdown result = new SalaryBreakdown();
        result.month = yearMonth;
        result.tripsCount = trips.size();

        for (Trip trip : trips) {
            result.totalDistance += trip.distance;

            long tripTotalDays = calculateTotalDays(trip.startDate, trip.endDate);
            long tripBelarusDays = Math.max(0, tripTotalDays - trip.russiaDays);

            result.totalBelarusDays += tripBelarusDays;
            result.totalRussiaDays += trip.russiaDays;

            long paidIdle = Math.max(0, trip.idleDays - 2);
            result.paidIdleDays += paidIdle;
        }

        for (Receipt receipt : receipts) {
            result.receiptsPayKopecks += receipt.amount;
        }

        result.distancePayKopecks = result.totalDistance * tariffPerKmKopecks;
        result.belarusPayKopecks = result.totalBelarusDays * belarusDailyKopecks;
        result.russiaPayKopecks = result.totalRussiaDays * russiaDailyKopecks;
        result.idlePayKopecks = result.paidIdleDays * idleDailyKopecks;

        result.totalKopecks = result.distancePayKopecks
                + result.belarusPayKopecks
                + result.russiaPayKopecks
                + result.idlePayKopecks
                + result.receiptsPayKopecks;

        return result;
    }

    public void saveBreakdownToHistory(SalaryBreakdown b) {
        Salary salary = new Salary();
        salary.month = b.month;
        salary.tripsCount = b.tripsCount;
        salary.totalDistance = b.totalDistance;
        salary.totalBelarusDays = b.totalBelarusDays;
        salary.totalRussiaDays = b.totalRussiaDays;
        salary.paidIdleDays = b.paidIdleDays;
        salary.distancePayKopecks = b.distancePayKopecks;
        salary.belarusPayKopecks = b.belarusPayKopecks;
        salary.russiaPayKopecks = b.russiaPayKopecks;
        salary.idlePayKopecks = b.idlePayKopecks;
        salary.receiptsPayKopecks = b.receiptsPayKopecks;
        salary.totalAmount = b.totalKopecks;

        dao.saveSalary(salary);
    }

    private long calculateTotalDays(String startStr, String endStr) {
        try {
            LocalDate start = LocalDate.parse(startStr);
            LocalDate end = LocalDate.parse(endStr);
            long days = ChronoUnit.DAYS.between(start, end) + 1;
            return Math.max(1, days);
        } catch (Exception e) {
            return 0;
        }
    }
}
