package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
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
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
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
    private boolean currentMonthClosed = false;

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

        binding.btnToggleCloseMonth.setOnClickListener(v -> {
            if (lastBreakdown == null) return;
            if (!currentMonthClosed) {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Закрыть месяц?")
                        .setMessage("Ведомость за " + formatMonthRu(selectedMonth) +
                                " будет отмечена как закрытая (расчёт завершён, остаток долга обнуляется).")
                        .setPositiveButton("Закрыть месяц", (d, w) -> {
                            currentMonthClosed = true;
                            saveCurrentBreakdownAndPayments();
                            renderMonthPaymentsAndTotals();
                            Toast.makeText(requireContext(), "Месяц закрыт ✓", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Отмена", null)
                        .show();
            } else {
                currentMonthClosed = false;
                saveCurrentBreakdownAndPayments();
                renderMonthPaymentsAndTotals();
                Toast.makeText(requireContext(), "Месяц снова открыт", Toast.LENGTH_SHORT).show();
            }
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
                currentMonthClosed = saved.isClosed;
            } else {
                currentMonthPayments = new ArrayList<>();
                currentMonthClosed = false;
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
        binding.tvSalaryTripsHeader.setText("Отчёт по каждому рейсу (" + breakdown.tripReports.size() + ") — нажмите для просмотра:");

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
            tvHeader.setText(String.format(Locale.US, "Рейс №%s (%s) — %.2f %s  📤",
                    tr.tripDisplayNumber, tr.periodText, tr.tripNetKopecks / 100.0, breakdown.targetCurrency));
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

            card.setOnClickListener(v -> {
                TripCalculationFragment frag = TripCalculationFragment.newInstance(tr.tripId, selectedCurrency);
                frag.show(getParentFragmentManager(), "trip_calculation");
            });

            container.addView(card);
        }
    }
    private void showAddMonthPaymentDialog() {
        if (lastBreakdown == null) return;

        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(pad, pad, pad, 0);

        LinearLayout catRow = new LinearLayout(requireContext());
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setGravity(Gravity.CENTER_VERTICAL);

        Spinner spCat = new Spinner(requireContext());
        spCat.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnAddCat = new Button(requireContext());
        btnAddCat.setText("+");
        btnAddCat.setMinimumWidth(0);
        btnAddCat.setMinWidth(0);

        Button btnRemoveCat = new Button(requireContext());
        btnRemoveCat.setText("−");
        btnRemoveCat.setTextColor(Color.parseColor("#C62828"));
        btnRemoveCat.setMinimumWidth(0);
        btnRemoveCat.setMinWidth(0);

        catRow.addView(spCat);
        catRow.addView(btnAddCat);
        catRow.addView(btnRemoveCat);
        layout.addView(catRow);

        EditText etNote = new EditText(requireContext());
        etNote.setHint("Наименование платежа (напр. Аванс на карту)");
        layout.addView(etNote);

        setupPaymentCategorySpinner(spCat, btnAddCat, btnRemoveCat, etNote);

        String[] currencies = {"BYN", "EUR", "USD", "RUB"};
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);

        EditText etAmount = new EditText(requireContext());
        etAmount.setHint("Сумма");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmount.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Spinner spCurrency = new Spinner(requireContext());
        spCurrency.setAdapter(new ArrayAdapter<String>(requireContext(),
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

    private void setupPaymentCategorySpinner(Spinner spinner, Button btnAdd, Button btnRemove, EditText etTarget) {
        List<String> items = new ArrayList<>();
        items.add("Выберите тип платежа...");
        items.addAll(settingsManager.getPaymentCategories());

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);

        final boolean[] skipFirst = {true};
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (skipFirst[0]) {
                    skipFirst[0] = false;
                    return;
                }
                if (pos > 0) {
                    etTarget.setText(items.get(pos));
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        btnAdd.setOnClickListener(v -> {
            EditText etNewCat = new EditText(requireContext());
            etNewCat.setHint("Название платежа (напр. Аванс)");
            LinearLayout box = new LinearLayout(requireContext());
            box.setPadding(48, 24, 48, 8);
            box.addView(etNewCat, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            new AlertDialog.Builder(requireContext())
                    .setTitle("Новый тип платежа")
                    .setView(box)
                    .setPositiveButton("Добавить", (d, w) -> {
                        String cat = etNewCat.getText().toString().trim();
                        if (cat.isEmpty()) return;
                        settingsManager.addPaymentCategory(cat);
                        items.clear();
                        items.add("Выберите тип платежа...");
                        items.addAll(settingsManager.getPaymentCategories());
                        adapter.notifyDataSetChanged();
                        int newIdx = items.indexOf(cat);
                        if (newIdx > 0) spinner.setSelection(newIdx);
                        etTarget.setText(cat);
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });

        btnRemove.setOnClickListener(v -> {
            List<String> currentCats = settingsManager.getPaymentCategories();
            if (currentCats.isEmpty()) {
                Toast.makeText(requireContext(), "Список пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] catArray = currentCats.toArray(new String[0]);
            new AlertDialog.Builder(requireContext())
                    .setTitle("Удалить тип платежа")
                    .setItems(catArray, (d, which) -> {
                        String toRemove = catArray[which];
                        settingsManager.removePaymentCategory(toRemove);
                        items.clear();
                        items.add("Выберите тип платежа...");
                        items.addAll(settingsManager.getPaymentCategories());
                        adapter.notifyDataSetChanged();
                        spinner.setSelection(0);
                        if (etTarget.getText().toString().trim().equalsIgnoreCase(toRemove)) {
                            etTarget.setText("");
                        }
                        Toast.makeText(requireContext(), "Удалено: " + toRemove, Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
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
        if (currentMonthClosed) {
            binding.tvSalaryTotal.setText("МЕСЯЦ ЗАКРЫТ ✓");
            binding.tvSalaryTotal.setTextColor(Color.parseColor("#2E7D32"));
            binding.btnToggleCloseMonth.setText("🔓 Переоткрыть месяц");
            binding.btnToggleCloseMonth.setTextColor(Color.parseColor("#EF6C00"));
        } else {
            binding.tvSalaryTotal.setText(String.format(Locale.US,
                    "ИТОГО К ВЫПЛАТЕ: %.2f %s", remaining / 100.0, selectedCurrency));
            binding.tvSalaryTotal.setTextColor(Color.parseColor("#1565C0"));
            binding.btnToggleCloseMonth.setText("🔒 Закрыть месяц");
            binding.btnToggleCloseMonth.setTextColor(Color.parseColor("#2E7D32"));
        }
    }
    private void saveCurrentBreakdownAndPayments() {
        if (lastBreakdown == null) return;
        salaryService.saveBreakdownToHistory(lastBreakdown);
        Salary saved = dao.getSalaryByMonth(lastBreakdown.monthKey);
        if (saved != null) {
            saved.paymentsJson = SalaryHistoryFragment.serializePayments(currentMonthPayments);
            saved.isClosed = currentMonthClosed;
            dao.saveSalary(saved);
        }
    }
    private void shareFullMonthReport() {
        String title = formatMonthRu(selectedMonth);
        String baseReport = SalaryService.buildShareableReportText(lastBreakdown, title);
        long totalPaid = 0L;
        for (SalaryHistoryFragment.PaymentRecord p : currentMonthPayments) {
            totalPaid += settingsManager.convertKopecks(p.amountKopecks, p.currency, selectedCurrency);
        }
        String fullText = SalaryService.buildFullMonthShareableReport(
                baseReport,
                selectedCurrency,
                lastBreakdown.totalKopecks,
                currentMonthPayments,
                totalPaid,
                currentMonthClosed
        );
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Отчёт по зарплате за " + title);
        sendIntent.putExtra(Intent.EXTRA_TEXT, fullText);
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