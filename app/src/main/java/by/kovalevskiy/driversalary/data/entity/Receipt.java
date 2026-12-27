package by.kovalevskiy.driversalary.data.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "receipts",
        foreignKeys = @ForeignKey(
                entity = Trip.class,
                parentColumns = "id",
                childColumns = "tripId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = {@Index("tripId")}
)
public class Receipt {
    public static final int TYPE_RECEIPT = 0;   // Обычный чек (компенсация +)
    public static final int TYPE_BONUS = 1;     // Разовая доплата (+)
    public static final int TYPE_DEDUCTION = 2; // Разовое удержание / штраф (-)

    @PrimaryKey(autoGenerate = true)
    public long id;

    public String itemName;       // Товар, услуга или причина платежа
    public String date;           // Дата ("2026-12-12")
    public long amount;           // Сумма (в копейках/центах)
    public long tripId;           // ID рейса
    public String currency;       // Валюта ("BYN", "EUR", "USD", "RUB")
    public int entryType;         // 0 = чек (+), 1 = доплата (+), 2 = удержание/штраф (-)
}
