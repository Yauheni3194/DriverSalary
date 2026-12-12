package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.databinding.FragmentSalaryBinding;
import by.kovalevskiy.driversalary.service.BackupService;
import by.kovalevskiy.driversalary.service.SalaryService;

public class SalaryFragment extends Fragment {

    private FragmentSalaryBinding binding;
    private SalaryService salaryService;
    private YearMonth selectedMonth = YearMonth.now();
    private SalaryService.SalaryBreakdown lastCalculatedBreakdown = null;

    private static final String PREFS_NAME = "driver_salary_rates";

    private AppDatabase db;
    private BackupService backupService;

    private final androidx.activity.result.ActivityResultLauncher<String> exportBackupLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"), uri -> {
                if (uri == null) return;
                try (java.io.OutputStream os = requireContext().getContentResolver().openOutputStream(uri)) {
                    String json = backupService.exportToJson();
                    os.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    Toast.makeText(requireContext(), "Резервная копия сохранена!", Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(requireContext(), "Ошибка сохранения: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });

    private final androidx.activity.result.ActivityResultLauncher<String[]> importBackupLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                try (java.io.InputStream is = requireContext().getContentResolver().openInputStream(uri);
                     java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(is, java.nio.charset.StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line).append("\n");
                    String stats = backupService.importFromJson(sb.toString());
                    hideResultCard();
                    new AlertDialog.Builder(requireContext()).setTitle("Данные восстановлены").setMessage(stats).setPositiveButton("Отлично", null).show();
                } catch (Exception e) {
                    Toast.makeText(requireContext(), "Ошибка чтения файла копии", Toast.LENGTH_LONG).show();
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        // 1. Сначала создаём binding (обязательно первой строкой!)
        binding = FragmentSalaryBinding.inflate(inflater, container, false);

        // 2. Инициализируем базу данных и сервисы
        db = AppDatabase.getInstance(requireContext());
        salaryService = new SalaryService(db.appDao());
        backupService = new BackupService(db.appDao());

        // 3. Оформляем карточку результата
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(16f);
        cardBg.setColor(Color.parseColor("#E3F2FD"));
        cardBg.setStroke(2, Color.parseColor("#90CAF9"));
        binding.cardSalaryResult.setBackground(cardBg);

        restoreSavedRates();
        updateMonthTitle();

        // 4. Привязываем все кнопки (теперь binding уже существует)
        binding.btnSalaryPrevMonth.setOnClickListener(v -> {
            selectedMonth = selectedMonth.minusMonths(1);
            updateMonthTitle();
            hideResultCard();
        });

        binding.btnSalaryNextMonth.setOnClickListener(v -> {
            selectedMonth = selectedMonth.plusMonths(1);
            updateMonthTitle();
            hideResultCard();
        });

        binding.btnSalaryFilterMonth.setOnClickListener(v -> showYearPickerDialog());

        binding.btnCalculateSalary.setOnClickListener(v -> performCalculation());

        binding.btnSaveSalaryHistory.setOnClickListener(v -> {
            if (lastCalculatedBreakdown != null) {
                salaryService.saveBreakdownToHistory(lastCalculatedBreakdown);
                binding.btnSaveSalaryHistory.setText("✓ Сохранено в историю");
                binding.btnSaveSalaryHistory.setEnabled(false);
                Toast.makeText(requireContext(), "Ведомость сохранена в историю!", Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnShareSalary.setOnClickListener(v -> {
            if (lastCalculatedBreakdown == null) return;
            String report = "Ведомость за " + binding.btnSalaryFilterMonth.getText().toString().replace(" ▼", "") + "\n\n" +
                    binding.tvSalaryDetails.getText().toString() + "\n\n" +
                    binding.tvSalaryTotal.getText().toString();
            android.content.Intent sendIntent = new android.content.Intent(android.content.Intent.ACTION_SEND);
            sendIntent.setType("text/plain");
            sendIntent.putExtra(android.content.Intent.EXTRA_TEXT, report);
            startActivity(android.content.Intent.createChooser(sendIntent, "Отправить ведомость через"));
        });

        binding.btnSalaryRules.setOnClickListener(v -> showSalaryRulesDialog());

        binding.btnSalaryHistory.setOnClickListener(v ->
                requireActivity().getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.fragment_container, new SalaryHistoryFragment())
                        .addToBackStack(null)
                        .commit()
        );

        binding.btnBackupExport.setOnClickListener(v ->
                exportBackupLauncher.launch("DriverSalary_Backup_" + java.time.LocalDate.now() + ".json")
        );

        binding.btnBackupImport.setOnClickListener(v ->
                new AlertDialog.Builder(requireContext())
                        .setTitle("Восстановление из копии")
                        .setMessage("Текущие данные на телефоне будут заменены данными из выбранного файла. Продолжить?")
                        .setPositiveButton("Выбрать файл", (d, w) -> importBackupLauncher.launch(new String[]{"application/json", "*/*"}))
                        .setNegativeButton("Отмена", null)
                        .show()
        );

        return binding.getRoot();
    }

    private void hideResultCard() {
        lastCalculatedBreakdown = null;
        binding.cardSalaryResult.setVisibility(View.GONE);
    }

    private void updateMonthTitle() {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
        String title = selectedMonth.format(fmt);
        title = title.substring(0, 1).toUpperCase() + title.substring(1);
        binding.btnSalaryFilterMonth.setText(title + " ▼");
    }

    private void showYearPickerDialog() {
        int startYear = 2026;
        int endYear = Math.max(YearMonth.now().getYear(), startYear) + 1;

        List<String> years = new ArrayList<>();
        for (int y = startYear; y <= endYear; y++) {
            years.add(String.valueOf(y));
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Выберите год")
                .setItems(years.toArray(new String[0]), (d, which) -> {
                    int pickedYear = Integer.parseInt(years.get(which));
                    showMonthPickerDialog(pickedYear);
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
                .setItems(monthNames, (d, monthIndex) -> {
                    selectedMonth = YearMonth.of(pickedYear, monthIndex + 1);
                    updateMonthTitle();
                    hideResultCard();
                })
                .setNegativeButton("Назад", (d, w) -> showYearPickerDialog())
                .show();
    }

    private void performCalculation() {
        long tariffKmKopecks = parseKopecks(binding.etTariffKm, "Введите тариф за 1 км");
        if (tariffKmKopecks < 0) return;

        long dailyRbKopecks = parseKopecks(binding.etDailyRb, "Введите суточные по РБ");
        if (dailyRbKopecks < 0) return;

        long dailyRfKopecks = parseKopecks(binding.etDailyRf, "Введите суточные по РФ");
        if (dailyRfKopecks < 0) return;

        long idleRateKopecks = parseKopecks(binding.etIdleRate, "Введите ставку за простой");
        if (idleRateKopecks < 0) return;

        saveRates();

        try {
            SalaryService.SalaryBreakdown res = salaryService.calculatePreview(
                    selectedMonth.toString(),
                    tariffKmKopecks,
                    dailyRbKopecks,
                    dailyRfKopecks,
                    idleRateKopecks
            );

            lastCalculatedBreakdown = res;
            binding.cardSalaryResult.setVisibility(View.VISIBLE);
            binding.btnSaveSalaryHistory.setText("✓ Сохранить расчёт в историю");
            binding.btnSaveSalaryHistory.setEnabled(true);

            binding.tvSalaryTotal.setText(String.format(Locale.getDefault(),
                    "Итого к выплате: %.2f руб.", res.totalKopecks / 100.0));

            String details = String.format(Locale.getDefault(),
                    "Завершённых рейсов: %d\n" +
                            "• Пробег (%d км): %.2f руб.\n" +
                            "• Суточные РБ (%d дн.): %.2f руб.\n" +
                            "• Суточные РФ (%d дн.): %.2f руб.\n" +
                            "• Простой с 3-го дня (%d опл. дн.): %.2f руб.\n" +
                            "• Компенсация по чекам: %.2f руб.",
                    res.tripsCount,
                    res.totalDistance, res.distancePayKopecks / 100.0,
                    res.totalBelarusDays, res.belarusPayKopecks / 100.0,
                    res.totalRussiaDays, res.russiaPayKopecks / 100.0,
                    res.paidIdleDays, res.idlePayKopecks / 100.0,
                    res.receiptsPayKopecks / 100.0
            );
            binding.tvSalaryDetails.setText(details);

        } catch (IllegalStateException blockedEx) {
            hideResultCard();
            new AlertDialog.Builder(requireContext())
                    .setTitle("Расчёт заблокирован")
                    .setMessage(blockedEx.getMessage())
                    .setPositiveButton("Понятно", null)
                    .show();
        }
    }

    private void showSalaryRulesDialog() {
        String rulesText =
                "1. Расчётный месяц:\n" +
                        "Рейс и все привязанные к нему чеки относятся к тому месяцу, в котором рейс был завершён (по дате окончания).\n\n" +
                        "2. Незавершённые рейсы («В ПУТИ») и переход на новый месяц:\n" +
                        "• Если рейс открыт в прошлом месяце и не закрыт к наступлению нового месяца — он автоматически переходит в новый месяц. Предыдущий месяц можно рассчитать без него.\n" +
                        "• Расчёт зарплаты за месяц, в котором рейс висит открытым (и последующие месяцы), блокируется до тех пор, пока поездка не будет завершена.\n\n" +
                        "3. Формула расчёта:\n" +
                        "• Пробег: Общий километраж за месяц × Тариф за 1 км.\n" +
                        "• Суточные (РБ и РФ): 1-й день (выезд) и последний день (возвращение) всегда считаются по Беларуси. Остальные дни делятся на РФ и РБ согласно данным рейса.\n" +
                        "• Простой: Первые 2 дня простоя в рейсе не оплачиваются. Оплата начисляется начиная с 3-го дня: (Дни простоя − 2) × Ставка за простой.\n" +
                        "• Чеки: Сумма всех чеков по завершённым рейсам месяца прибавляется к итоговой выплате.";

        new AlertDialog.Builder(requireContext())
                .setTitle("Правила и формула расчёта")
                .setMessage(rulesText)
                .setPositiveButton("Понятно", null)
                .show();
    }

    private long parseKopecks(EditText field, String errorMsg) {
        String text = field.getText().toString().trim().replace(",", ".");
        if (text.isEmpty()) {
            field.setError(errorMsg);
            return -1;
        }
        try {
            double val = Double.parseDouble(text);
            if (val < 0) {
                field.setError("Значение не может быть отрицательным");
                return -1;
            }
            return Math.round(val * 100);
        } catch (NumberFormatException e) {
            field.setError("Некорректное число");
            return -1;
        }
    }

    private void saveRates() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString("tariff_km", binding.etTariffKm.getText().toString().trim())
                .putString("daily_rb", binding.etDailyRb.getText().toString().trim())
                .putString("daily_rf", binding.etDailyRf.getText().toString().trim())
                .putString("idle_rate", binding.etIdleRate.getText().toString().trim())
                .apply();
    }
    private void restoreSavedRates() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        binding.etTariffKm.setText(prefs.getString("tariff_km", ""));
        binding.etDailyRb.setText(prefs.getString("daily_rb", ""));
        binding.etDailyRf.setText(prefs.getString("daily_rf", ""));
        binding.etIdleRate.setText(prefs.getString("idle_rate", ""));
    }
}