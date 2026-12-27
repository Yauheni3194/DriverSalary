package by.kovalevskiy.driversalary.ui;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.databinding.FragmentSalaryBinding;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;

public class SalaryFragment extends Fragment {

    private FragmentSalaryBinding binding;
    private AppDao dao;
    private SettingsManager settingsManager;
    private SalaryService salaryService;

    private YearMonth selectedMonth = YearMonth.now();
    private String selectedCurrency = "BYN";
    private SalaryService.SalaryBreakdown lastBreakdown;
    private List<SalaryHistoryFragment.PaymentRecord> currentMonthPayments = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSalaryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        AppDatabase db = AppDatabase.getInstance(requireContext());
        dao = db.appDao();
        settingsManager = new SettingsManager(requireContext());
        salaryService = new SalaryService(dao, settingsManager);

        selectedCurrency = settingsManager.getSelectedSalaryCurrency();
        syncCurrencyChipUi();
        updateMonthLabel();

        binding.btnPrevSalaryMonth.setOnClickListener(v -> {
            selectedMonth = selectedMonth.minusMonths(1);
            updateMonthLabel();
            binding.cardSalaryResult.setVisibility(View.GONE);
        });

        binding.btnNextSalaryMonth.setOnClickListener(v -> {
            selectedMonth = selectedMonth.plusMonths(1);
            updateMonthLabel();
            binding.cardSalaryResult.setVisibility(View.GONE);
        });

        binding.btnPickSalaryMonth.setOnClickListener(v -> showYearMonthDialog());

        binding.chipGroupCurrency.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chip_curr_byn) selectedCurrency = "BYN";
            else if (id == R.id.chip_curr_eur) selectedCurrency = "EUR";
            else if (id == R.id.chip_curr_usd) selectedCurrency = "USD";
            else if (id == R.id.chip_curr_rub) selectedCurrency = "RUB";

            settingsManager.setSelectedSalaryCurrency(selectedCurrency);
            if (binding.cardSalaryResult.getVisibility() == View.VISIBLE) {
                runCalculation();
            }
        });

        binding.btnCalculateSalary.setOnClickListener(v -> runCalculation());

        binding.btnAddMonthPayment.setOnClickListener(v -> showAddMonthPaymentDialog());

        binding.btnSaveSalaryHistory.setOnClickListener(v -> {
            if (lastBreakdown == null) return;
            saveCurrentBreakdownAndPayments();
            Toast.makeText(requireContext(), "Ведомость за " + formatMonthRu(selectedMonth) + " сохранена", Toast.LENGTH_SHORT).show();
        });

        binding.btnShareSalaryReport.setOnClickListener(v -> {
            if (lastBreakdown == null) return;
            shareFullMonthReport();
        });

        binding.btnFormulaInfo.setOnClickListener(v -> showFormulaRulesDialog());

        binding.btnOpenSalaryHistory.setOnClickListener(v -> {
            SalaryHistoryFragment historyFragment = new SalaryHistoryFragment();
            historyFragment.show(getParentFragmentManager(), "salary_history");
        });
    }

    private void syncCurrencyChipUi() {
        switch (selectedCurrency) {
            case "EUR":
                binding.chipCurrEur.setChecked(true);
                break;
            case "USD":
                binding.chipCurrUsd.setChecked(true);
                break;
            case "RUB":
                binding.chipCurrRub.setChecked(true);
                break;
            default:
                binding.chipCurrByn.setChecked(true);
                break;
        }
    }

    private void updateMonthLabel() {
        binding.btnPickSalaryMonth.setText(formatMonthRu(selectedMonth));
    }

    private String formatMonthRu(YearMonth ym) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
        String raw = ym.format(fmt);
        return raw.substring(0, 1).toUpperCase(Locale.getDefault()) + raw.substring(1);
    }

    private void showYearMonthDialog() {
        final String[] years = {"2026", "2027", "2028", "2029", "2030"};
        final String[] months = {
                "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
                "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        };

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Выберите год")
                .setItems(years, (d, yearIdx) -> {
                    int year = Integer.parseInt(years[yearIdx]);
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Выберите месяц (" + year + ")")
                            .setItems(months, (d2, monthIdx) -> {
                                selectedMonth = YearMonth.of(year, monthIdx + 1);
                                updateMonthLabel();
                                binding.cardSalaryResult.setVisibility(View.GONE);
                            })
                            .show();
                })
                .show();
    }

    private void runCalculation() {
        try {
            String ymStr = selectedMonth.toString();
            lastBreakdown = salaryService.calculateForMonth(ymStr, selectedCurrency);

            Salary saved = dao.getSalaryByMonth(ymStr);
            if (saved != null) {
                currentMonthPayments = SalaryHistoryFragment.parsePayments(saved.paymentsJson);
            } else {
                currentMonthPayments = new ArrayList<>();
            }

            binding.cardSalaryResult.setVisibility(View.VISIBLE);
            binding.tvSalaryResultTitle.setText("Ведомость за " + formatMonthRu(selectedMonth) + " (рейсов: " + lastBreakdown.tripsCount + ")");

            renderBreakdownCells(lastBreakdown);
            renderTripReports(lastBreakdown);
            renderMonthPaymentsAndTotals();
        } catch (IllegalStateException ex) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Расчёт невозможен")
                    .setMessage(ex.getMessage())
                    .setPositiveButton("Понятно", null)
                    .show();
        }
    }

    private void renderBreakdownCells(SalaryService.SalaryBreakdown breakdown) {
        LinearLayout container = binding.layoutSalaryItemsContainer;
        container.removeAllViews();

        if (breakdown.items.isEmpty()) {
            TextView tvEmpty = new TextView(requireContext());
            tvEmpty.setText("За этот месяц нет начислений");
            tvEmpty.setTextColor(Color.parseColor("#757575"));
            container.addView(tvEmpty);
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (10 * density);
        int padV = (int) (8 * density);
        int marginB = (int) (6 * density);

        for (SalaryService.BreakdownItem item : breakdown.items) {
            LinearLayout cell = new LinearLayout(requireContext());
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            bg.setColor(item.isDeduction ? Color.parseColor("#FFEBEE") : Color.parseColor("#F5F7FA"));
            bg.setStroke((int) density, item.isDeduction ? Color.parseColor("#FFCDD2") : Color.parseColor("#E0E4E8"));
            cell.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginB;
            cell.setLayoutParams(lp);

            LinearLayout leftCol = new LinearLayout(requireContext());
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(requireContext());
            tvName.setText(item.title);
            tvName.setTextSize(14f);
            tvName.setTypeface(null, Typeface.BOLD);
            tvName.setTextColor(Color.parseColor("#212121"));
            TextView tvSub = new TextView(requireContext());
            tvSub.setText(item.subtitle);
            tvSub.setTextSize(12f);
            tvSub.setTextColor(Color.parseColor("#616161"));
            leftCol.addView(tvName);
            leftCol.addView(tvSub);
            TextView tvAmount = new TextView(requireContext());
            String sign = item.isDeduction ? "−" : "+";
            tvAmount.setText(String.format(Locale.US, "%s%.2f %s",
                    sign, item.amountKopecks / 100.0, breakdown.targetCurrency));
            tvAmount.setTextSize(15f);
            tvAmount.setTypeface(null, Typeface.BOLD);
            tvAmount.setTextColor(item.isDeduction ? Color.parseColor("#C62828") : Color.parseColor("#1B5E20"));
            cell.addView(leftCol);
            cell.addView(tvAmount);
            container.addView(cell);
        }
    }
    private void renderTripReports(SalaryService.SalaryBreakdown breakdown) {
        LinearLayout container = binding.layoutSalaryTripsContainer;
        container.removeAllViews();
        if (breakdown.tripReports.isEmpty()) {
            binding.tvSalaryTripsHeader.setVisibility(View.GONE);
            return;
        }
        binding.tvSalaryTripsHeader.setVisibility(View.VISIBLE);
        binding.tvSalaryTripsHeader.setText("Отчёт по каждому рейсу (" + breakdown.tripReports.size() + ") — нажмите для отправки:");
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (10 * density);
        int marginB = (int) (6 * density);
        for (SalaryService.TripReportItem tr : breakdown.tripReports) {
            LinearLayout card = new LinearLayout(requireContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, pad);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            bg.setColor(Color.parseColor("#F0F7FF"));
            bg.setStroke((int) density, Color.parseColor("#BBDEFB"));
            card.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginB;
            card.setLayoutParams(lp);
            TextView tvHeader = new TextView(requireContext());
            tvHeader.setText(String.format(Locale.US, "Рейс №%d (%s) — %.2f %s  📤",
                    tr.tripId, tr.periodText, tr.tripNetKopecks / 100.0, breakdown.targetCurrency));
            tvHeader.setTextSize(14f);
            tvHeader.setTypeface(null, Typeface.BOLD);
            tvHeader.setTextColor(Color.parseColor("#0D47A1"));
            TextView tvBody = new TextView(requireContext());
            StringBuilder bodySb = new StringBuilder();
            bodySb.append("Маршрут: ").append(tr.routeSummary).append("\n");
            bodySb.append(String.format(Locale.US, "Пробег: %d км | Простой: %d дн.", tr.distance, tr.idleDays));
            if (tr.receiptsPayKopecks > 0) {
                bodySb.append(String.format(Locale.US, " | Чеки: +%.2f %s",
                        tr.receiptsPayKopecks / 100.0, breakdown.targetCurrency));
            }
            tvBody.setText(bodySb.toString());
            tvBody.setTextSize(12.5f);
            tvBody.setTextColor(Color.parseColor("#424242"));
            card.addView(tvHeader);
            card.addView(tvBody);
// При клике на рейс открываем его полный расчёт и отправку
            card.setOnClickListener(v -> showSingleTripReportDialog(tr.tripId));
            container.addView(card);
        }
    }
    private void showSingleTripReportDialog(long tripId) {
        Trip trip = dao.getTripById(tripId);
        if (trip == null) {
            Toast.makeText(requireContext(), "Рейс не найден", Toast.LENGTH_SHORT).show();
            return;
        }
        SalaryService.SalaryBreakdown tripCalc = salaryService.calculateForSingleTrip(trip, selectedCurrency);
        String singleReportText = SalaryService.buildShareableReportText(tripCalc, "Рейс №" + trip.id);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Отчёт по рейсу №" + trip.id)
                .setMessage(singleReportText)
                .setPositiveButton("📤 Отправить рейс", (d, w) -> {
                    Intent sendIntent = new Intent(Intent.ACTION_SEND);
                    sendIntent.setType("text/plain");
                    sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Отчёт по рейсу №" + trip.id);
                    sendIntent.putExtra(Intent.EXTRA_TEXT, singleReportText);
                    startActivity(Intent.createChooser(sendIntent, "Отправить отчёт по рейсу..."));
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }
    private void showAddMonthPaymentDialog() {
        if (lastBreakdown == null) return;
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);
        EditText etNote = new EditText(requireContext());
        etNote.setHint("Что за платёж (напр. Аванс на карту, Расчёт)");
        layout.addView(etNote);
        String[] currencies = {"BYN", "EUR", "USD", "RUB"};
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Сумма");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_dropdown_item, currencies));
        for (int i = 0; i < currencies.length; i++) {
            if (currencies[i].equalsIgnoreCase(selectedCurrency)) {
                spCurrency.setSelection(i);
                break;
            }
        }
        row.addView(etAmount);
        row.addView(spCurrency);
        layout.addView(row);
        EditText etDate = new EditText(requireContext());
        etDate.setHint("Дата платежа");
        etDate.setText(LocalDate.now().toString());
        etDate.setFocusable(false);
        etDate.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            new DatePickerDialog(requireContext(), (view, y, m, d) ->
                    etDate.setText(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)),
                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
        });
        layout.addView(etDate);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Новый платёж от бухгалтера")
                .setView(layout)
                .setPositiveButton("Добавить", (d, w) -> {
                    String raw = etAmount.getText().toString().trim().replace(',', '.');
                    if (raw.isEmpty()) return;
                    double val;
                    try {
                        val = Double.parseDouble(raw);
                    } catch (NumberFormatException e) {
                        Toast.makeText(requireContext(), "Некорректная сумма", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String payCur = currencies[spCurrency.getSelectedItemPosition()];
                    String note = etNote.getText().toString().trim();
                    if (note.isEmpty()) note = "Платёж от бухгалтера";
                    currentMonthPayments.add(new SalaryHistoryFragment.PaymentRecord(
                            etDate.getText().toString(),
                            Math.round(val * 100),
                            payCur,
                            note
                    ));
                    saveCurrentBreakdownAndPayments();
                    renderMonthPaymentsAndTotals();
                    Toast.makeText(requireContext(), "Платёж записан", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
    private void renderMonthPaymentsAndTotals() {
        if (lastBreakdown == null) return;
        LinearLayout container = binding.layoutMonthPaymentsContainer;
        container.removeAllViews();
        binding.tvNoMonthPayments.setVisibility(currentMonthPayments.isEmpty() ? View.VISIBLE : View.GONE);
        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (10 * density);
        int padV = (int) (6 * density);
        int marginB = (int) (6 * density);
        long totalPaidInSelectedCur = 0L;
        for (int i = 0; i < currentMonthPayments.size(); i++) {
            final int idx = i;
            SalaryHistoryFragment.PaymentRecord p = currentMonthPayments.get(i);
            long converted = settingsManager.convertKopecks(p.amountKopecks, p.currency, selectedCurrency);
            totalPaidInSelectedCur += converted;
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(padH, padV, padH, padV);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            bg.setColor(Color.parseColor("#E8F5E9"));
            bg.setStroke((int) density, Color.parseColor("#C8E6C9"));
            row.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginB;
            row.setLayoutParams(lp);
            TextView tvPay = new TextView(requireContext());
            tvPay.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tvPay.setText(String.format(Locale.US, "%s (%s) — %.2f %s",
                    p.note, p.date, p.amountKopecks / 100.0, p.currency));
            tvPay.setTextSize(13.5f);
            tvPay.setTextColor(Color.parseColor("#1B5E20"));
            MaterialButton btnRemove = new MaterialButton(requireContext(), null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnRemove.setText("✕");
            btnRemove.setMinimumWidth(0);
            btnRemove.setMinWidth(0);
            btnRemove.setOnClickListener(v -> {
                currentMonthPayments.remove(idx);
                saveCurrentBreakdownAndPayments();
                renderMonthPaymentsAndTotals();
            });
            row.addView(tvPay);
            row.addView(btnRemove);
            container.addView(row);
        }
        long accrued = lastBreakdown.totalKopecks;
        long remaining = accrued - totalPaidInSelectedCur;
        binding.tvSalaryAccruedSub.setText(String.format(Locale.US,
                "Начислено за месяц: %.2f %s", accrued / 100.0, selectedCurrency));
        binding.tvSalaryPaidSub.setText(String.format(Locale.US,
                "Выплачено бухгалтером: −%.2f %s", totalPaidInSelectedCur / 100.0, selectedCurrency));
        binding.tvSalaryTotal.setText(String.format(Locale.US,
                "ИТОГО К ВЫПЛАТЕ: %.2f %s", remaining / 100.0, selectedCurrency));
    }
    private void saveCurrentBreakdownAndPayments() {
        if (lastBreakdown == null) return;
        salaryService.saveBreakdownToHistory(lastBreakdown);
        Salary saved = dao.getSalaryByMonth(lastBreakdown.monthKey);
        if (saved != null) {
            saved.paymentsJson = SalaryHistoryFragment.serializePayments(currentMonthPayments);
            dao.saveSalary(saved);
        }
    }
    private void shareFullMonthReport() {
        String title = formatMonthRu(selectedMonth);
        StringBuilder full = new StringBuilder(SalaryService.buildShareableReportText(lastBreakdown, title));
        long totalPaid = 0L;
        for (SalaryHistoryFragment.PaymentRecord p : currentMonthPayments) {
            totalPaid += settingsManager.convertKopecks(p.amountKopecks, p.currency, selectedCurrency);
        }
        long remaining = lastBreakdown.totalKopecks - totalPaid;
        full.append("\n--------------------------------\n");
        full.append(String.format(Locale.US, "Выплачено бухгалтером: %.2f %s\n", totalPaid / 100.0, selectedCurrency));
        full.append(String.format(Locale.US, "ИТОГО ОСТАТОК К ВЫПЛАТЕ: %.2f %s\n", remaining / 100.0, selectedCurrency));
        if (!currentMonthPayments.isEmpty()) {
            full.append("Платежи:\n");
            for (SalaryHistoryFragment.PaymentRecord p : currentMonthPayments) {
                full.append(String.format(Locale.US, "• %s (%s): %.2f %s\n",
                        p.note, p.date, p.amountKopecks / 100.0, p.currency));
            }
        }
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Отчёт по зарплате за " + title);
        sendIntent.putExtra(Intent.EXTRA_TEXT, full.toString());
        startActivity(Intent.createChooser(sendIntent, "Отправить отчёт через..."));
    }
    private void showFormulaRulesDialog() {
        StringBuilder sb = new StringBuilder();
        sb.append("Актуальные параметры расчёта из Настроек:\n\n");
        long kmKopecks = settingsManager.getTariffPerKmKopecks();
        String kmCur = settingsManager.getTariffPerKmCurrency();
        if (kmKopecks > 0) {
            sb.append(String.format(Locale.US, "• Пробег: %.2f %s за 1 км\n", kmKopecks / 100.0, kmCur));
        } else {
            sb.append("• Пробег: 0.00 (отключено)\n");
        }
        long idleKopecks = settingsManager.getIdleRateKopecks();
        String idleCur = settingsManager.getIdleRateCurrency();
        int freeIdle = settingsManager.getFreeIdleDays();
        String idleStart = (freeIdle <= 0) ? "с 1-го дня" : ("с " + (freeIdle + 1) + "-го дня, беспл.: " + freeIdle);
        sb.append(String.format(Locale.US, "• Простой: %.2f %s / день (%s)\n", idleKopecks / 100.0, idleCur, idleStart));
        List<SettingsManager.CountryRate> countries = settingsManager.getAllCountryRates();
        if (!countries.isEmpty()) {
            sb.append("\n• Суточные по странам:\n");
            for (SettingsManager.CountryRate r : countries) {
                sb.append(String.format(Locale.US, "   — %s: %.2f %s / день\n",
                        r.country, r.dailyKopecks / 100.0, r.currency));
            }
        } else {
            sb.append("\n• Суточные по странам: не настроены\n");
        }
        List<SettingsManager.CustomFormulaRule> rules = settingsManager.getCustomFormulaRules();
        if (!rules.isEmpty()) {
            sb.append("\n• Дополнительные пункты формулы:\n");
            for (SettingsManager.CustomFormulaRule rule : rules) {
                String sign = rule.isAddition ? "+" : "−";
                String period = "PER_TRIP".equals(rule.type) ? "за каждый рейс" : "в месяц";
                sb.append(String.format(Locale.US, "   — %s: %s%.2f %s (%s)\n",
                        rule.name, sign, rule.value, rule.currency, period));
            }
        }
        sb.append("\n• Чеки:\n");
        sb.append("   — Компенсируемые чеки прибавляются (+)\n");
        sb.append("\nВсе суммы автоматически пересчитываются в выбранную валюту ведомости (").append(selectedCurrency).append(") по курсам из Настроек.");
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Актуальные правила расчёта")
                .setMessage(sb.toString())
                .setPositiveButton("Понятно", null)
                .show();
    }
    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}