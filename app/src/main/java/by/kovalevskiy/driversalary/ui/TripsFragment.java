package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.databinding.FragmentTripsBinding;

public class TripsFragment extends Fragment {

    private FragmentTripsBinding binding;
    private AppDatabase db;
    private List<Trip> currentTrips = new ArrayList<>();

    private YearMonth selectedMonth = YearMonth.now();
    private boolean showAllMode = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentTripsBinding.inflate(inflater, container, false);
        db = AppDatabase.getInstance(requireContext());

        binding.btnPrevMonth.setOnClickListener(v -> {
            showAllMode = false;
            selectedMonth = selectedMonth.minusMonths(1);
            loadTrips();
        });

        binding.btnNextMonth.setOnClickListener(v -> {
            showAllMode = false;
            selectedMonth = selectedMonth.plusMonths(1);
            loadTrips();
        });

        binding.btnFilterMonth.setOnClickListener(v -> showMonthYearPickerDialog());

        loadTrips();

        // Проверка перед созданием нового рейса: нельзя создать второй, если уже есть рейс "В пути"
        binding.btnAddTrip.setOnClickListener(v -> {
            Trip activeTrip = db.appDao().getActiveTrip();
            if (activeTrip != null) {
                new AlertDialog.Builder(requireContext())
                        .setTitle("Есть активный рейс")
                        .setMessage("Рейс №" + activeTrip.id + " (от " + activeTrip.startDate + ") сейчас находится в статусе «В пути».\n\nСначала завершите его, прежде чем открывать новый рейс.")
                        .setPositiveButton("Открыть рейс №" + activeTrip.id, (d, w) -> showTripDialog(activeTrip))
                        .setNegativeButton("Закрыть", null)
                        .show();
                return;
            }
            showTripDialog(null);
        });

        binding.listTrips.setOnItemClickListener((parent, view, position, id) -> {
            Trip selectedTrip = currentTrips.get(position);
            showTripDialog(selectedTrip);
        });

        return binding.getRoot();
    }

    private void showMonthYearPickerDialog() {
        int startYear = 2026;
        int endYear = Math.max(YearMonth.now().getYear(), startYear) + 1;

        List<String> options = new ArrayList<>();
        options.add("Показать все рейсы");

        for (int year = startYear; year <= endYear; year++) {
            options.add(String.valueOf(year));
        }

        String[] yearOptions = options.toArray(new String[0]);

        new AlertDialog.Builder(requireContext())
                .setTitle("Выберите год")
                .setItems(yearOptions, (dialog, which) -> {
                    if (which == 0) {
                        showAllMode = true;
                        loadTrips();
                    } else {
                        int pickedYear = Integer.parseInt(yearOptions[which]);
                        showMonthPickerDialog(pickedYear);
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showMonthPickerDialog(int pickedYear) {
        String[] monthNames = {
                "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
                "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        };

        new AlertDialog.Builder(requireContext())
                .setTitle("Выберите месяц (" + pickedYear + ")")
                .setItems(monthNames, (dialog, monthIndex) -> {
                    showAllMode = false;
                    selectedMonth = YearMonth.of(pickedYear, monthIndex + 1);
                    loadTrips();
                })
                .setNegativeButton("Назад", (dialog, which) -> showMonthYearPickerDialog())
                .show();
    }

    private void loadTrips() {
        List<Trip> resultList = new ArrayList<>();

        // Активный рейс "В пути" всегда закрепляем самым первым в списке, чтобы водитель его не потерял
        Trip activeTrip = db.appDao().getActiveTrip();
        if (activeTrip != null) {
            resultList.add(activeTrip);
        }

        if (showAllMode) {
            binding.btnFilterMonth.setText("Все рейсы ▼");
            resultList.addAll(db.appDao().getAllCompletedTrips());
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
            String monthTitle = selectedMonth.format(fmt);
            monthTitle = monthTitle.substring(0, 1).toUpperCase() + monthTitle.substring(1);
            binding.btnFilterMonth.setText(monthTitle + " ▼");

            resultList.addAll(db.appDao().getCompletedTripsByMonth(selectedMonth.toString()));
        }

        currentTrips = resultList;
        binding.listTrips.setAdapter(new TripsAdapter());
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

    // Кастомный адаптер для красивого цветового выделения активного рейса "В ПУТИ"
    private class TripsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return currentTrips.size();
        }

        @Override
        public Trip getItem(int position) {
            return currentTrips.get(position);
        }

        @Override
        public long getItemId(int position) {
            return currentTrips.get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(requireContext()).inflate(R.layout.item_trip, parent, false);
            }

            Trip t = getItem(position);
            View root = convertView.findViewById(R.id.item_trip_root);
            TextView tvTitle = convertView.findViewById(R.id.tv_trip_title);
            TextView tvStatus = convertView.findViewById(R.id.tv_trip_status);
            TextView tvDetails = convertView.findViewById(R.id.tv_trip_details);

            int receiptsCount = db.appDao().getReceiptsByTripId(t.id).size();

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(16f);

            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(10f);

            if (!t.isCompleted) {
                // Яркое выделение активного рейса "В ПУТИ" (мягкий янтарно-золотистый фон)
                cardBg.setColor(Color.parseColor("#FFF8E1"));
                cardBg.setStroke(3, Color.parseColor("#FFA000"));
                root.setBackground(cardBg);

                badgeBg.setColor(Color.parseColor("#FF8F00"));
                tvStatus.setBackground(badgeBg);
                tvStatus.setText("В ПУТИ");
                tvStatus.setTextColor(Color.WHITE);

                tvTitle.setText(String.format(Locale.getDefault(), "Рейс №%d (старт %s)", t.id, t.startDate));
                tvDetails.setText(String.format(Locale.getDefault(),
                        "Начальный одометр: %d км | Чеков: %d\nНажмите, чтобы добавить чек или завершить рейс",
                        t.startOdometer, receiptsCount));
            } else {
                // Спокойная карточка завершённого рейса
                cardBg.setColor(Color.parseColor("#F5F5F5"));
                cardBg.setStroke(2, Color.parseColor("#E0E0E0"));
                root.setBackground(cardBg);

                badgeBg.setColor(Color.parseColor("#2E7D32"));
                tvStatus.setBackground(badgeBg);
                tvStatus.setText("ЗАВЕРШЁН");
                tvStatus.setTextColor(Color.WHITE);

                long totalDays = calculateTotalDays(t.startDate, t.endDate);
                long belarusDays = Math.max(0, totalDays - t.russiaDays);

                tvTitle.setText(String.format(Locale.getDefault(), "Рейс №%d (%s — %s)", t.id, t.startDate, t.endDate));
                tvDetails.setText(String.format(Locale.getDefault(),
                        "Пробег: %d км | Всего: %d дн. (РБ: %d, РФ: %d) | Простой: %d дн. | Чеков: %d",
                        t.distance, totalDays, belarusDays, t.russiaDays, t.idleDays, receiptsCount));
            }

            return convertView;
        }
    }

    private void showTripDialog(@Nullable Trip existingTrip) {
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_trip, null);
        TextView tvDialogHint = dialogView.findViewById(R.id.tv_dialog_hint);
        EditText etStartDate = dialogView.findViewById(R.id.et_start_date);
        EditText etStartOdo = dialogView.findViewById(R.id.et_start_odo);
        EditText etEndDate = dialogView.findViewById(R.id.et_end_date);
        EditText etEndOdo = dialogView.findViewById(R.id.et_end_odo);
        EditText etRussiaDays = dialogView.findViewById(R.id.et_russia_days);
        EditText etIdleDays = dialogView.findViewById(R.id.et_idle_days);
        Button btnAddReceiptInTrip = dialogView.findViewById(R.id.btn_add_receipt_in_trip);
        TextView tvTripReceipts = dialogView.findViewById(R.id.tv_trip_receipts);
        etStartDate.setOnClickListener(v -> {
            etStartDate.setError(null);
            pickDate(etStartDate);
        });
        etEndDate.setOnClickListener(v -> {
            etEndDate.setError(null);
            pickDate(etEndDate);
        });
        boolean isEditMode = (existingTrip != null);
        if (isEditMode) {
            etStartDate.setText(existingTrip.startDate);
            etStartOdo.setText(String.valueOf(existingTrip.startOdometer));
            if (existingTrip.endDate != null && !existingTrip.endDate.isEmpty()) {
                etEndDate.setText(existingTrip.endDate);
            }
            if (existingTrip.endOdometer > 0) {
                etEndOdo.setText(String.valueOf(existingTrip.endOdometer));
            }
            etRussiaDays.setText(String.valueOf(existingTrip.russiaDays));
            etIdleDays.setText(String.valueOf(existingTrip.idleDays));
            tvDialogHint.setText(existingTrip.isCompleted
                    ? "Рейс завершён. Вы можете отредактировать данные или чеки."
                    : "Рейс в пути. Заполните дату окончания и конечный одометр, чтобы завершить его.");
            btnAddReceiptInTrip.setVisibility(View.VISIBLE);
            tvTripReceipts.setVisibility(View.VISIBLE);
            updateTripReceiptsText(existingTrip.id, tvTripReceipts);
            btnAddReceiptInTrip.setOnClickListener(v ->
                    showAddReceiptForTripDialog(existingTrip.id, () -> {
                        updateTripReceiptsText(existingTrip.id, tvTripReceipts);
                        loadTrips();
                    })
            );
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(isEditMode ? "Рейс №" + existingTrip.id : "Новый рейс (старт)")
                .setView(dialogView)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null);
        if (isEditMode) {
            builder.setNeutralButton("Удалить", (dialog, which) -> {
                db.appDao().deleteReceiptsByTripId(existingTrip.id);
                db.appDao().deleteTrip(existingTrip);
                loadTrips();
                Toast.makeText(requireContext(), "Рейс и все его чеки удалены", Toast.LENGTH_SHORT).show();
            });
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String startStr = etStartDate.getText().toString().trim();
            String endStr = etEndDate.getText().toString().trim();
            String endOdoStr = etEndOdo.getText().toString().trim();
            if (startStr.isEmpty()) {
                etStartDate.setError("Выберите дату начала");
                Toast.makeText(requireContext(), "Выберите дату начала рейса", Toast.LENGTH_SHORT).show();
                return;
            }
            int startOdo;
            try {
                startOdo = Integer.parseInt(etStartOdo.getText().toString().trim());
            } catch (NumberFormatException e) {
                etStartOdo.setError("Введите начальный одометр");
                return;
            }
// Определяем, пытается ли водитель завершить рейс или оставляет его "В пути"
            boolean hasEndDate = !endStr.isEmpty();
            boolean hasEndOdo = !endOdoStr.isEmpty();
            if (hasEndDate != hasEndOdo) {
                if (!hasEndDate) {
                    etEndDate.setError("Укажите дату окончания для завершения");
                } else {
                    etEndOdo.setError("Укажите конечный одометр для завершения");
                }
                Toast.makeText(requireContext(),
                        "Для завершения рейса заполните и дату окончания, и конечный одометр", Toast.LENGTH_LONG).show();
                return;
            }
            Trip trip = isEditMode ? existingTrip : new Trip();
            trip.startDate = startStr;
            trip.startOdometer = startOdo;
            if (!hasEndDate) {
// Сохраняем рейс в статусе "В пути"
                trip.isCompleted = false;
                trip.endDate = "";
                trip.endOdometer = 0;
                trip.distance = 0;
                trip.russiaDays = 0;
                trip.idleDays = 0;
            } else {
// Валидация при завершении рейса
                LocalDate startDate = LocalDate.parse(startStr);
                LocalDate endDate = LocalDate.parse(endStr);
                if (endDate.isBefore(startDate)) {
                    etEndDate.setError("Дата окончания раньше даты начала");
                    Toast.makeText(requireContext(), "Дата окончания не может быть раньше начала", Toast.LENGTH_SHORT).show();
                    return;
                }
                int endOdo;
                try {
                    endOdo = Integer.parseInt(endOdoStr);
                } catch (NumberFormatException e) {
                    etEndOdo.setError("Введите число");
                    return;
                }
                if (endOdo < startOdo) {
                    etEndOdo.setError("Конечный одометр меньше начального");
                    Toast.makeText(requireContext(), "Конечный одометр меньше начального", Toast.LENGTH_SHORT).show();
                    return;
                }
                int russiaDays;
                try {
                    russiaDays = Integer.parseInt(etRussiaDays.getText().toString().trim());
                } catch (NumberFormatException e) {
                    etRussiaDays.setError("Введите число");
                    return;
                }
                long totalDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
                long maxRussiaDays = Math.max(0, totalDays - 2);
                if (russiaDays < 0 || russiaDays > maxRussiaDays) {
                    etRussiaDays.setError("Максимум " + maxRussiaDays + " дн. (1-й и последний день в РБ)");
                    Toast.makeText(requireContext(),
                            "Дней в РФ не может быть больше " + maxRussiaDays + " (1-й и последний день в Беларуси)",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                int idleDays;
                try {
                    idleDays = Integer.parseInt(etIdleDays.getText().toString().trim());
                } catch (NumberFormatException e) {
                    etIdleDays.setError("Введите число");
                    return;
                }
                if (idleDays < 0 || idleDays > totalDays) {
                    etIdleDays.setError("От 0 до " + totalDays + " дн.");
                    Toast.makeText(requireContext(), "Дней простоя не может быть больше длительности рейса", Toast.LENGTH_SHORT).show();
                    return;
                }
                trip.isCompleted = true;
                trip.endDate = endStr;
                trip.endOdometer = endOdo;
                trip.distance = endOdo - startOdo;
                trip.russiaDays = russiaDays;
                trip.idleDays = idleDays;
            }
            if (isEditMode) {
                db.appDao().updateTrip(trip);
                Toast.makeText(requireContext(),
                        trip.isCompleted ? "Рейс завершён и сохранён!" : "Рейс «В пути» обновлён!",
                        Toast.LENGTH_SHORT).show();
            } else {
                db.appDao().insertTrip(trip);
                Toast.makeText(requireContext(),
                        trip.isCompleted ? "Рейс сохранён!" : "Рейс открыт (статус: В пути)!",
                        Toast.LENGTH_SHORT).show();
            }
            loadTrips();
            dialog.dismiss();
        });
    }
    private void updateTripReceiptsText(long tripId, TextView tvTarget) {
        List<Receipt> receipts = db.appDao().getReceiptsByTripId(tripId);
        if (receipts.isEmpty()) {
            tvTarget.setText("Чеки по рейсу: пока нет");
            return;
        }
        StringBuilder sb = new StringBuilder("Чеки по рейсу:\n");
        for (Receipt r : receipts) {
            sb.append(String.format(Locale.getDefault(), "• Чек №%d: %s (%s) — %.2f руб.\n",
                    r.id, r.itemName, r.date, r.amount / 100.0));
        }
        tvTarget.setText(sb.toString().trim());
    }
    private void showAddReceiptForTripDialog(long tripId, Runnable onSaved) {
        View receiptView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_receipt, null);
        EditText etItemName = receiptView.findViewById(R.id.et_item_name);
        EditText etDate = receiptView.findViewById(R.id.et_receipt_date);
        EditText etAmount = receiptView.findViewById(R.id.et_receipt_amount);
        etDate.setOnClickListener(v -> {
            etDate.setError(null);
            pickDate(etDate);
        });
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("Добавить чек к рейсу №" + tripId)
                .setView(receiptView)
                .setPositiveButton("Добавить", null)
                .setNegativeButton("Отмена", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = etItemName.getText().toString().trim();
            String date = etDate.getText().toString().trim();
            if (name.isEmpty()) {
                etItemName.setError("Введите название");
                return;
            }
            if (date.isEmpty()) {
                Trip targetTrip = db.appDao().getTripById(tripId);
                if (targetTrip != null) {
                    LocalDate receiptDate = LocalDate.parse(date);
                    LocalDate tripStart = LocalDate.parse(targetTrip.startDate);
                    if (receiptDate.isBefore(tripStart)) {
                        String msg = "Дата чека раньше старта рейса (" + targetTrip.startDate + ")";
                        etDate.setError(msg);
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (targetTrip.isCompleted && targetTrip.endDate != null && !targetTrip.endDate.isEmpty()) {
                        LocalDate tripEnd = LocalDate.parse(targetTrip.endDate);
                        if (receiptDate.isAfter(tripEnd)) {
                            String msg = "Дата чека должна быть в рамках рейса (" + targetTrip.startDate + " — " + targetTrip.endDate + ")";
                            etDate.setError(msg);
                            Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                            return;
                        }
                    }
                }
            }
            long amountKopecks;
            try {
                double amountRub = Double.parseDouble(etAmount.getText().toString().trim().replace(",", "."));
                if (amountRub <= 0) {
                    etAmount.setError("Сумма должна быть больше 0");
                    return;
                }
                amountKopecks = Math.round(amountRub * 100);
            } catch (Exception e) {
                etAmount.setError("Введите корректную сумму");
                return;
            }
            Receipt receipt = new Receipt();
            receipt.tripId = tripId;
            receipt.itemName = name;
            receipt.date = date;
            receipt.amount = amountKopecks;
            db.appDao().insertReceipt(receipt);
            onSaved.run();
            Toast.makeText(requireContext(), "Чек привязан к рейсу!", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
    }
    private void pickDate(EditText target) {
        Calendar c = Calendar.getInstance();
        new DatePickerDialog(requireContext(), (view, year, month, dayOfMonth) -> {
            String dateStr = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth);
            target.setText(dateStr);
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }
}