package by.kovalevskiy.driversalary.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "salaries")
public class Salary {
    @PrimaryKey
    @NonNull
    public String month = "";          // Формат "2026-12"

    public int tripsCount;             // Количество завершённых рейсов
    public int totalDistance;          // Общий пробег (км)
    public long totalBelarusDays;      // Общее число оплаченных дней (для совместимости)
    public long totalRussiaDays;       // Устаревшее поле
    public long paidIdleDays;          // Оплачиваемых дней простоя

    public long distancePayKopecks;    // Сумма за пробег (в выбранной валюте)
    public long belarusPayKopecks;     // Сумма всех суточных (в выбранной валюте)
    public long russiaPayKopecks;      // Устаревшее поле
    public long idlePayKopecks;        // Сумма за простой (в выбранной валюте)
    public long receiptsPayKopecks;    // Компенсация по чекам (в выбранной валюте)
    public long totalAmount;           // Итого к выплате (в копейках/центах выбранной валюты)

    public String currency;            // Валюта расчёта ("BYN", "EUR", "USD", "RUB")
    public String detailsText;         // Полная детализация расчёта (страны, конструктор, курсы, чеки)
    public String paymentsJson;        // JSON переводов от бухгалтера за этот месяц
    public boolean isClosed;           // true = Месяц закрыт водителем
    public String rulesSnapshotJson;   // JSON-снимок правил расчёта, закреплённый за этим месяцем
}