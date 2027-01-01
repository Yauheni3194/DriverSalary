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
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.databinding.FragmentSalaryBinding;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;
public class SalaryFragment extends Fragment {

    public static class PaymentRecord {
        public String date;
        public long amountKopecks;
        public String currency;
        public String note;

        public PaymentRecord(String date, long amountKopecks, String currency, String note) {
            this.date = date;
            this.amountKopecks = amountKopecks;
            this.currency = currency;
            this.note = note;
        }
    }

    private FragmentSalaryBinding binding;
    private AppDao dao;
    private SettingsManager settingsManager;
    private SalaryService salaryService;

    private String selectedYearFilter = String.valueOf(YearMonth.now().getYear());
    private String selectedStatusFilter = "ALL";
    private List<Salary> yearMatchedSalaries = new ArrayList<Salary>();
    private List<Salary> filteredSalaries = new ArrayList<Salary>();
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

        selectedYearFilter = settingsManager.getHistoryYearFilter(selectedYearFilter);
        selectedStatusFilter = settingsManager.getHistoryStatusFilter();

        getParentFragmentManager().setFragmentResultListener(
                "salary_calculation_changed",
                getViewLifecycleOwner(),
                (requestKey, result) -> refreshAll()
        );

        binding.btnDismissReopenedNotice.setOnClickListener(v -> {
            settingsManager.clearAllReopenedMonths();
            refreshAll();
        });

        updateYearFilterButtonText();
        updateStatusFilterButtonText();

        binding.btnHistoryYearFilter.setOnClickListener(v -> showYearFilterDialog());
        binding.btnHistoryStatusFilter.setOnClickListener(v -> showStatusFilterDialog());
        binding.btnHistorySummarize.setOnClickListener(v -> showSummarizeDialog());
        binding.btnOpenNewSalarySheet.setOnClickListener(v -> showOpenNewSheetDialog());

        refreshAll();
    }
    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && dao != null) {
            refreshAll();
        }
    }

    private void refreshAll() {
        updateReopenedMonthsBanner();
        loadHistory();
    }

    private void updateReopenedMonthsBanner() {
        if (binding == null) return;
        List<String> reopened = settingsManager.getReopenedClosedMonths();
        if (reopened.isEmpty()) {
            binding.cardReopenedMonthsNotice.setVisibility(View.GONE);
            return;
        }
        List<String> names = new ArrayList<String>();
        for (String ym : reopened) {
            names.add(formatMonthTitle(ym));
        }
        binding.tvReopenedMonthsText.setText(
                "⚠️ Закрытые месяцы были открыты из-за изменения данных:\n" +
                        String.join(", ", names) +
                        "\nПроверьте расчёт и закройте их снова."
        );
        binding.cardReopenedMonthsNotice.setVisibility(View.VISIBLE);
    }

    private void updateYearFilterButtonText() {
        if ("ALL".equals(selectedYearFilter)) {
            binding.btnHistoryYearFilter.setText("За всё время ▼");
        } else {
            binding.btnHistoryYearFilter.setText(selectedYearFilter + " год ▼");
        }
    }

    private void updateStatusFilterButtonText() {
        if ("OPEN".equals(selectedStatusFilter)) {
            binding.btnHistoryStatusFilter.setText("Открытые ▼");
        } else if ("CLOSED".equals(selectedStatusFilter)) {
            binding.btnHistoryStatusFilter.setText("Закрытые ▼");
        } else {
            binding.btnHistoryStatusFilter.setText("Статус: Все ▼");
        }
    }
    private void showYearFilterDialog() {
        List<String> labels = new ArrayList<String>();
        final List<String> codes = new ArrayList<String>();

        labels.add("За всё время");
        codes.add("ALL");

        int curYear = YearMonth.now().getYear();
        for (int y = curYear + 1; y >= 2026; y--) {
            labels.add(y + " год");
            codes.add(String.valueOf(y));
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Выберите период")
                .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                    selectedYearFilter = codes.get(which);
                    settingsManager.setHistoryYearFilter(selectedYearFilter);
                    updateYearFilterButtonText();
                    loadHistory();
                })
                .show();
    }

    private void showStatusFilterDialog() {
        final String[] labels = {"Все месяцы", "Только открытые", "Только закрытые"};
        final String[] codes = {"ALL", "OPEN", "CLOSED"};

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Фильтр по статусу")
                .setItems(labels, (dialog, which) -> {
                    selectedStatusFilter = codes[which];
                    settingsManager.setHistoryStatusFilter(selectedStatusFilter);
                    updateStatusFilterButtonText();
                    loadHistory();
                })
                .show();
    }

    private void showOpenNewSheetDialog() {
        final String[] years = {"2026", "2027", "2028", "2029", "2030"};
        final String[] months = {
                "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
                "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        };

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Открыть ведомость — выберите год")
                .setItems(years, (d, yearIdx) -> {
                    int pickedYear = Integer.parseInt(years[yearIdx]);
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Выберите месяц (" + pickedYear + ")")
                            .setItems(months, (d2, monthIdx) -> {
                                YearMonth ym = YearMonth.of(pickedYear, monthIdx + 1);
                                String ymStr = ym.toString();
                                Salary existing = dao.getSalaryByMonth(ymStr);

                                if (!"ALL".equals(selectedYearFilter) && !String.valueOf(pickedYear).equals(selectedYearFilter)) {
                                    selectedYearFilter = String.valueOf(pickedYear);
                                    settingsManager.setHistoryYearFilter(selectedYearFilter);
                                    updateYearFilterButtonText();
                                }

                                if (existing != null) {
                                    refreshAll();
                                    Toast.makeText(requireContext(),
                                            "Ведомость за " + formatMonthTitle(ymStr) + " уже существует!",
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Salary newSheet = new Salary();
                                    newSheet.month = ymStr;
                                    newSheet.currency = settingsManager.getSelectedSalaryCurrency();
                                    newSheet.paymentsJson = "[]";
                                    newSheet.isClosed = false;
                                    newSheet.rulesSnapshotJson = settingsManager.exportCalculationRulesSnapshotJson();
                                    dao.saveSalary(newSheet);
                                    salaryService.syncSalaryForMonthDataChange(ymStr);
                                    refreshAll();
                                    Toast.makeText(requireContext(),
                                            "Ведомость за " + formatMonthTitle(ymStr) + " открыта",
                                            Toast.LENGTH_SHORT).show();
                                }
                            })
                            .show();
                })
                .show();
    }

    private void loadHistory() {
        List<Salary> all = dao.getAllSalaries();
        yearMatchedSalaries.clear();
        filteredSalaries.clear();

        for (Salary s : all) {
            boolean matchesYear = "ALL".equals(selectedYearFilter)
                    || (s.month != null && s.month.startsWith(selectedYearFilter));
            if (!matchesYear) continue;

            yearMatchedSalaries.add(s);

            if ("OPEN".equals(selectedStatusFilter) && s.isClosed) continue;
            if ("CLOSED".equals(selectedStatusFilter) && !s.isClosed) continue;
            filteredSalaries.add(s);
        }

        binding.btnHistorySummarize.setVisibility(yearMatchedSalaries.isEmpty() ? View.GONE : View.VISIBLE);

        if (filteredSalaries.isEmpty()) {
            binding.tvHistoryEmpty.setVisibility(View.VISIBLE);
            binding.listSalaryHistory.setVisibility(View.GONE);
        } else {
            binding.tvHistoryEmpty.setVisibility(View.GONE);
            binding.listSalaryHistory.setVisibility(View.VISIBLE);
            binding.listSalaryHistory.setAdapter(new HistoryAdapter());
        }
    }
    private void showSummarizeDialog() {
        if (yearMatchedSalaries.isEmpty()) return;

        String baseCur = settingsManager.getSelectedSalaryCurrency();

        long closedPaid = 0L;
        int closedTrips = 0;
        long closedDays = 0L;
        int closedDist = 0;

        long openAccrued = 0L;
        long openPaid = 0L;
        int openTrips = 0;
        long openDays = 0L;
        int openDist = 0;
        List<String> openMonthNames = new ArrayList<String>();

        for (Salary s : yearMatchedSalaries) {
            String sCur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
            long paidNative = getTotalPaidKopecks(s);
            long paidBase = settingsManager.convertKopecks(paidNative, sCur, baseCur);

            if (s.isClosed) {
                closedPaid += paidBase;
                closedTrips += s.tripsCount;
                closedDays += s.totalBelarusDays;
                closedDist += s.totalDistance;
            } else {
                openAccrued += settingsManager.convertKopecks(s.totalAmount, sCur, baseCur);
                openPaid += paidBase;
                openTrips += s.tripsCount;
                openDays += s.totalBelarusDays;
                openDist += s.totalDistance;
                openMonthNames.add(formatMonthTitle(s.month));
            }
        }
        float density = getResources().getDisplayMetrics().density;
        int outerPad = (int) (16 * density);
        int cardPad = (int) (14 * density);

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(outerPad, outerPad, outerPad, (int) (4 * density));

        LinearLayout closedBox = new LinearLayout(requireContext());
        closedBox.setOrientation(LinearLayout.VERTICAL);
        closedBox.setPadding(cardPad, cardPad, cardPad, cardPad);
        GradientDrawable closedBg = new GradientDrawable();
        closedBg.setCornerRadius(12 * density);
        closedBg.setColor(Color.parseColor("#F1F8E9"));
        closedBg.setStroke((int) density, Color.parseColor("#C8E6C9"));
        closedBox.setBackground(closedBg);

        TextView tvClosedTitle = new TextView(requireContext());
        tvClosedTitle.setText("Закрытые месяцы");
        tvClosedTitle.setTextSize(15.5f);
        tvClosedTitle.setTypeface(null, Typeface.BOLD);
        tvClosedTitle.setTextColor(Color.parseColor("#1B5E20"));

        TextView tvClosedBody = new TextView(requireContext());
        tvClosedBody.setText(String.format(Locale.US,
                "Выплачено: %.2f %s\nРейсов: %d | Дней: %d | Пробег: %d км",
                closedPaid / 100.0, baseCur, closedTrips, closedDays, closedDist));
        tvClosedBody.setTextSize(14f);
        tvClosedBody.setTextColor(Color.parseColor("#212121"));
        tvClosedBody.setPadding(0, (int) (6 * density), 0, 0);

        closedBox.addView(tvClosedTitle);
        closedBox.addView(tvClosedBody);
        root.addView(closedBox);

        if (!openMonthNames.isEmpty()) {
            LinearLayout openBox = new LinearLayout(requireContext());
            openBox.setOrientation(LinearLayout.VERTICAL);
            openBox.setPadding(cardPad, cardPad, cardPad, cardPad);
            LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            openLp.topMargin = (int) (10 * density);
            openBox.setLayoutParams(openLp);

            GradientDrawable openBg = new GradientDrawable();
            openBg.setCornerRadius(12 * density);
            openBg.setColor(Color.parseColor("#F0F7FF"));
            openBg.setStroke((int) density, Color.parseColor("#BBDEFB"));
            openBox.setBackground(openBg);

            TextView tvOpenTitle = new TextView(requireContext());
            tvOpenTitle.setText("Открытые месяцы (" + String.join(", ", openMonthNames) + ")");
            tvOpenTitle.setTextSize(15.5f);
            tvOpenTitle.setTypeface(null, Typeface.BOLD);
            tvOpenTitle.setTextColor(Color.parseColor("#1565C0"));

            long openRemaining = openAccrued - openPaid;
            TextView tvOpenBody = new TextView(requireContext());
            tvOpenBody.setText(String.format(Locale.US,
                    "Начислено: %.2f %s\nВыплачено: %.2f %s\nОстаток: %.2f %s\nРейсов: %d | Дней: %d | Пробег: %d км",
                    openAccrued / 100.0, baseCur,
                    openPaid / 100.0, baseCur,
                    openRemaining / 100.0, baseCur,
                    openTrips, openDays, openDist));
            tvOpenBody.setTextSize(14f);
            tvOpenBody.setTextColor(Color.parseColor("#212121"));
            tvOpenBody.setPadding(0, (int) (6 * density), 0, 0);

            openBox.addView(tvOpenTitle);
            openBox.addView(tvOpenBody);
            root.addView(openBox);
        }

        String periodTitle = "ALL".equals(selectedYearFilter) ? "за всё время" : ("за " + selectedYearFilter + " год");
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Сводка (" + periodTitle + ")")
                .setView(root)
                .setPositiveButton("Закрыть", null)
                .show();
    }
    private class HistoryAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return filteredSalaries.size();
        }

        @Override
        public Salary getItem(int position) {
            return filteredSalaries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Salary s = getItem(position);
            String cur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
            float density = getResources().getDisplayMetrics().density;
            int pad = (int) (14 * density);
            int btnHeight = (int) (42 * density);
            int btnPadH = (int) (6 * density);

            List<String> reopenedMonths = settingsManager.getReopenedClosedMonths();
            boolean isReopened = (!s.isClosed && s.month != null && reopenedMonths.contains(s.month));

            by.kovalevskiy.driversalary.data.entity.Trip activeTrip = dao.getActiveTrip();
            boolean hasActiveTripInThisMonth = (activeTrip != null
                    && activeTrip.startDate != null
                    && activeTrip.startDate.length() >= 7
                    && s.month != null
                    && s.month.equals(activeTrip.startDate.substring(0, 7)));

            boolean isInTripStatus = (!s.isClosed && (s.tripsCount == 0 || hasActiveTripInThisMonth));

            LinearLayout wrapper = new LinearLayout(requireContext());
            wrapper.setOrientation(LinearLayout.VERTICAL);
            int marginSide = (int) (2 * density);
            wrapper.setPadding(marginSide, marginSide, marginSide, marginSide);

            LinearLayout card = new LinearLayout(requireContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, pad);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(14 * density);
            if (s.isClosed) {
                bg.setColor(Color.parseColor("#F1F8E9"));
                bg.setStroke(Math.max(2, (int) (1.5f * density)), Color.parseColor("#81C784"));
            } else if (isInTripStatus) {
                bg.setColor(Color.parseColor("#FFEBEE"));
                bg.setStroke(Math.max(2, (int) (1.5f * density)), Color.parseColor("#EF9A9A"));
            } else {
                bg.setColor(Color.parseColor("#FFF8E1"));
                bg.setStroke(Math.max(2, (int) (1.5f * density)), Color.parseColor("#FFB300"));
            }
            card.setBackground(bg);

            LinearLayout topRow = new LinearLayout(requireContext());
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvMonth = new TextView(requireContext());
            tvMonth.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tvMonth.setText(formatMonthTitle(s.month) + " →");
            tvMonth.setTextSize(17f);
            tvMonth.setTypeface(null, Typeface.BOLD);
            if (s.isClosed) {
                tvMonth.setTextColor(Color.parseColor("#1B5E20"));
            } else if (isInTripStatus) {
                tvMonth.setTextColor(Color.parseColor("#C62828"));
            } else if (isReopened) {
                tvMonth.setTextColor(Color.parseColor("#BF360C"));
            } else {
                tvMonth.setTextColor(Color.parseColor("#E65100"));
            }
            tvMonth.setOnClickListener(v -> {
                if (s.month != null && !s.month.isEmpty()) {
                    SalaryCalculationDialogFragment calcDialog = SalaryCalculationDialogFragment.newInstance(s.month);
                    calcDialog.show(getParentFragmentManager(), "salary_calculation");
                }
            });

            TextView tvStatus = new TextView(requireContext());
            int badgePadH = (int) (10 * density);
            int badgePadV = (int) (5 * density);
            tvStatus.setPadding(badgePadH, badgePadV, badgePadH, badgePadV);
            tvStatus.setTextSize(12f);
            tvStatus.setTypeface(null, Typeface.BOLD);

            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(8 * density);
            if (s.isClosed) {
                tvStatus.setText("ЗАКРЫТ ✓");
                tvStatus.setTextColor(Color.parseColor("#1B5E20"));
                badgeBg.setColor(Color.parseColor("#C8E6C9"));
                badgeBg.setStroke((int) density, Color.parseColor("#66BB6A"));
            } else if (isInTripStatus) {
                tvStatus.setText("НОВЫЙ / В РЕЙСЕ");
                tvStatus.setTextColor(Color.parseColor("#C62828"));
                badgeBg.setColor(Color.parseColor("#FFCDD2"));
                badgeBg.setStroke((int) density, Color.parseColor("#E57373"));
            } else if (isReopened) {
                tvStatus.setText("ОТКРЫТ (ИЗМЕНЁН) ⚠️");
                tvStatus.setTextColor(Color.parseColor("#BF360C"));
                badgeBg.setColor(Color.parseColor("#FFCC80"));
                badgeBg.setStroke((int) density, Color.parseColor("#EF6C00"));
            } else {
                tvStatus.setText("ОТКРЫТ");
                tvStatus.setTextColor(Color.parseColor("#E65100"));
                badgeBg.setColor(Color.parseColor("#FFE0B2"));
                badgeBg.setStroke((int) density, Color.parseColor("#FFB300"));
            }
            tvStatus.setBackground(badgeBg);
            tvStatus.setOnClickListener(v -> showToggleStatusDialog(s));

            topRow.addView(tvMonth);
            topRow.addView(tvStatus);
            card.addView(topRow);

            long paid = getTotalPaidKopecks(s);

            if (s.isClosed) {
                TextView tvClosedPaid = new TextView(requireContext());
                tvClosedPaid.setText(String.format(Locale.US,
                        "Выплачено бухгалтером: %.2f %s", paid / 100.0, cur));
                tvClosedPaid.setTextSize(15f);
                tvClosedPaid.setTypeface(null, Typeface.BOLD);
                tvClosedPaid.setTextColor(Color.parseColor("#2E7D32"));
                tvClosedPaid.setPadding(0, (int) (8 * density), 0, (int) (10 * density));
                card.addView(tvClosedPaid);

                MaterialButton btnDetails = new MaterialButton(requireContext(), null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btnDetails.setText("Детали и отчёт");
                btnDetails.setTextSize(13f);
                btnDetails.setMaxLines(1);
                btnDetails.setInsetTop(0);
                btnDetails.setInsetBottom(0);
                btnDetails.setPadding(btnPadH, 0, btnPadH, 0);
                btnDetails.setTextColor(Color.parseColor("#2E7D32"));
                btnDetails.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#66BB6A")));
                btnDetails.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, btnHeight));
                btnDetails.setOnClickListener(v -> showSalaryActionsDialog(s));
                card.addView(btnDetails);
            } else {
                long remaining = s.totalAmount - paid;

                TextView tvSummary = new TextView(requireContext());
                tvSummary.setText(String.format(Locale.US,
                        "Начислено: %.2f %s\nВыплачено бухгалтером: %.2f %s\nОстаток долга: %.2f %s",
                        s.totalAmount / 100.0, cur, paid / 100.0, cur, remaining / 100.0, cur));
                tvSummary.setTextSize(14f);
                tvSummary.setTextColor(Color.parseColor("#424242"));
                tvSummary.setPadding(0, (int) (6 * density), 0, (int) (10 * density));
                card.addView(tvSummary);

                LinearLayout btnRow = new LinearLayout(requireContext());
                btnRow.setOrientation(LinearLayout.HORIZONTAL);
                btnRow.setGravity(Gravity.CENTER_VERTICAL);

                MaterialButton btnPay = new MaterialButton(requireContext(), null,
                        com.google.android.material.R.attr.materialButtonTonalStyle);
                btnPay.setText("+ Выплата");
                btnPay.setTextSize(13f);
                btnPay.setMaxLines(1);
                btnPay.setInsetTop(0);
                btnPay.setInsetBottom(0);
                btnPay.setPadding(btnPadH, 0, btnPadH, 0);
                if (isInTripStatus) {
                    btnPay.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#FFCDD2")));
                    btnPay.setTextColor(Color.parseColor("#C62828"));
                } else {
                    btnPay.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#FFE0B2")));
                    btnPay.setTextColor(Color.parseColor("#E65100"));
                }
                btnPay.setLayoutParams(new LinearLayout.LayoutParams(0, btnHeight, 1f));
                btnPay.setOnClickListener(v -> showAddPaymentDialog(s));

                View spacer = new View(requireContext());
                spacer.setLayoutParams(new LinearLayout.LayoutParams((int) (8 * density), 1));

                MaterialButton btnDetails = new MaterialButton(requireContext(), null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btnDetails.setText("Детали и отчёт");
                btnDetails.setTextSize(13f);
                btnDetails.setMaxLines(1);
                btnDetails.setInsetTop(0);
                btnDetails.setInsetBottom(0);
                btnDetails.setPadding(btnPadH, 0, btnPadH, 0);
                if (isInTripStatus) {
                    btnDetails.setTextColor(Color.parseColor("#C62828"));
                    btnDetails.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#E57373")));
                } else {
                    btnDetails.setTextColor(Color.parseColor("#EF6C00"));
                    btnDetails.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#FFB300")));
                }
                btnDetails.setLayoutParams(new LinearLayout.LayoutParams(0, btnHeight, 1f));
                btnDetails.setOnClickListener(v -> showSalaryActionsDialog(s));

                btnRow.addView(btnPay);
                btnRow.addView(spacer);
                btnRow.addView(btnDetails);
                card.addView(btnRow);
            }

            wrapper.addView(card);
            return wrapper;
        }
    }

    private void showToggleStatusDialog(Salary s) {
        String title = formatMonthTitle(s.month);
        if (!s.isClosed) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Закрыть месяц " + title + "?")
                    .setMessage("Ведомость будет отмечена как закрытая (расчёт завершён).")
                    .setPositiveButton("Закрыть", (d, w) -> {
                        s.isClosed = true;
                        dao.saveSalary(s);
                        settingsManager.clearReopenedMonth(s.month);
                        refreshAll();
                        Toast.makeText(requireContext(), "Месяц закрыт ✓", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        } else {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Открыть месяц " + title + "?")
                    .setMessage("Месяц уже был закрыт. Открыть его снова?")
                    .setPositiveButton("Открыть", (d, w) -> {
                        s.isClosed = false;
                        dao.saveSalary(s);
                        refreshAll();
                        Toast.makeText(requireContext(), "Месяц снова открыт", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        }
    }
    private void showAddPaymentDialog(Salary s) {
        String sCur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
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

        setupPaymentCategorySpinner(spCat, btnAddCat, btnRemoveCat);

        final String[] currencies = {"BYN", "EUR", "USD", "RUB"};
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
            if (currencies[i].equalsIgnoreCase(sCur)) {
                spCurrency.setSelection(i);
                break;
            }
        }

        row.addView(etAmount);
        row.addView(spCurrency);
        layout.addView(row);

        EditText etDate = new EditText(requireContext());
        etDate.setHint("Дата выплаты");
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
                .setTitle("Записать выплату (" + formatMonthTitle(s.month) + ")")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> {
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
                    Object sel = spCat.getSelectedItem();
                    String note = (sel != null && !sel.toString().trim().isEmpty())
                            ? sel.toString().trim()
                            : "Платёж от бухгалтера";

                    List<PaymentRecord> list = parsePayments(s.paymentsJson);
                    list.add(new PaymentRecord(etDate.getText().toString(), Math.round(val * 100), payCur, note));
                    s.paymentsJson = serializePayments(list);
                    dao.saveSalary(s);
                    refreshAll();
                    Toast.makeText(requireContext(), "Выплата записана", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
    private void setupPaymentCategorySpinner(Spinner spinner, Button btnAdd, Button btnRemove) {
        List<String> items = new ArrayList<String>(settingsManager.getPaymentCategories());
        if (items.isEmpty()) {
            items.add("Платёж от бухгалтера");
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);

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
                        items.addAll(settingsManager.getPaymentCategories());
                        adapter.notifyDataSetChanged();
                        int newIdx = items.indexOf(cat);
                        if (newIdx >= 0) spinner.setSelection(newIdx);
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
            final String[] catArray = currentCats.toArray(new String[0]);
            new AlertDialog.Builder(requireContext())
                    .setTitle("Удалить тип платежа")
                    .setItems(catArray, (d, which) -> {
                        String toRemove = catArray[which];
                        settingsManager.removePaymentCategory(toRemove);
                        items.clear();
                        items.addAll(settingsManager.getPaymentCategories());
                        if (items.isEmpty()) items.add("Платёж от бухгалтера");
                        adapter.notifyDataSetChanged();
                        spinner.setSelection(0);
                        Toast.makeText(requireContext(), "Удалено: " + toRemove, Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
    }
    private void showSalaryActionsDialog(Salary s) {
        String cur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
        List<PaymentRecord> payments = parsePayments(s.paymentsJson);
        long paid = getTotalPaidKopecks(s);
        long remaining = s.totalAmount - paid;

        StringBuilder info = new StringBuilder();
        info.append("Рейсов: ").append(s.tripsCount)
                .append(" | Дней: ").append(s.totalBelarusDays)
                .append(" | Пробег: ").append(s.totalDistance).append(" км\n\n");

        if (s.detailsText != null && !s.detailsText.trim().isEmpty()) {
            info.append("Начисления и вычеты:\n").append(s.detailsText).append("\n\n");
        }

        info.append(String.format(Locale.US, "Начислено: %.2f %s\n", s.totalAmount / 100.0, cur));
        info.append(String.format(Locale.US, "Выплачено бухгалтером: %.2f %s\n", paid / 100.0, cur));
        if (!payments.isEmpty()) {
            for (PaymentRecord p : payments) {
                info.append(String.format(Locale.US, "  • %s (%s): %.2f %s\n",
                        p.note, p.date, p.amountKopecks / 100.0, p.currency));
            }
        }
        if (s.isClosed) {
            info.append("Статус: МЕСЯЦ ЗАКРЫТ ✓");
        } else {
            info.append(String.format(Locale.US, "Остаток долга: %.2f %s", remaining / 100.0, cur));
        }

        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (18 * density);

        ScrollView scrollView = new ScrollView(requireContext());
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, pad);

        TextView tvInfo = new TextView(requireContext());
        tvInfo.setText(info.toString());
        tvInfo.setTextSize(14f);
        tvInfo.setTextColor(Color.parseColor("#212121"));
        tvInfo.setPadding(0, 0, 0, (int) (14 * density));
        container.addView(tvInfo);

        final androidx.appcompat.app.AlertDialog[] dialogHolder = new androidx.appcompat.app.AlertDialog[1];

        MaterialButton btnShare = new MaterialButton(requireContext());
        btnShare.setText("📤 Отправить отчёт бухгалтеру");
        btnShare.setOnClickListener(v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            shareHistorySalaryReport(s);
        });
        container.addView(btnShare);

        MaterialButton btnDeleteSalary = new MaterialButton(requireContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnDeleteSalary.setText("🗑 Удалить ведомость");
        btnDeleteSalary.setTextColor(Color.parseColor("#C62828"));
        btnDeleteSalary.setOnClickListener(v -> {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Удалить ведомость?")
                    .setMessage("Ведомость за " + formatMonthTitle(s.month) + " и все записанные в ней выплаты будут удалены.")
                    .setPositiveButton("Удалить", (d2, w2) -> {
                        settingsManager.clearReopenedMonth(s.month);
                        dao.deleteSalary(s);
                        if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                        refreshAll();
                        Toast.makeText(requireContext(), "Ведомость удалена", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
        container.addView(btnDeleteSalary);

        scrollView.addView(container);

        dialogHolder[0] = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Детали: " + formatMonthTitle(s.month))
                .setView(scrollView)
                .setPositiveButton("Закрыть окно", null)
                .show();
    }
    private void shareHistorySalaryReport(Salary s) {
        String title = formatMonthTitle(s.month);
        String cur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
        List<PaymentRecord> payments = parsePayments(s.paymentsJson);
        long paid = getTotalPaidKopecks(s);

        String baseReport;
        try {
            SettingsManager.CalculationRulesSnapshot rules =
                    (s.rulesSnapshotJson != null && !s.rulesSnapshotJson.trim().isEmpty())
                            ? settingsManager.parseRulesSnapshot(s.rulesSnapshotJson)
                            : settingsManager.getCurrentRulesSnapshot();
            SalaryService.SalaryBreakdown fresh = salaryService.calculateForMonth(s.month, cur, true, rules);
            baseReport = SalaryService.buildShareableReportText(fresh, title);
        } catch (Exception e) {
            StringBuilder fallback = new StringBuilder();
            fallback.append("📊 ОТЧЁТ ПО ЗАРПЛАТЕ: ").append(title).append("\n");
            fallback.append("Валюта ведомости: ").append(cur).append("\n");
            fallback.append("Всего рейсов: ").append(s.tripsCount).append(" | Пробег: ").append(s.totalDistance).append(" км\n");
            fallback.append("--------------------------------\n");
            if (s.detailsText != null && !s.detailsText.isEmpty()) {
                fallback.append(s.detailsText).append("\n");
            }
            fallback.append("--------------------------------\n");
            fallback.append(String.format(Locale.US, "💰 НАЧИСЛЕНО ЗА ПЕРИОД: %.2f %s", s.totalAmount / 100.0, cur));
            baseReport = fallback.toString();
        }

        String fullText = SalaryService.buildFullMonthShareableReport(
                baseReport,
                cur,
                s.totalAmount,
                payments,
                paid,
                s.isClosed
        );

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Отчёт по зарплате за " + title);
        sendIntent.putExtra(Intent.EXTRA_TEXT, fullText);
        startActivity(Intent.createChooser(sendIntent, "Отправить отчёт через..."));
    }
    private long getTotalPaidKopecks(Salary s) {
        String targetCur = (s.currency == null || s.currency.isEmpty()) ? "BYN" : s.currency;
        long sum = 0L;
        for (PaymentRecord p : parsePayments(s.paymentsJson)) {
            sum += settingsManager.convertKopecks(p.amountKopecks, p.currency, targetCur);
        }
        return sum;
    }

    private String formatMonthTitle(String ymStr) {
        try {
            YearMonth ym = YearMonth.parse(ymStr);
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
            String raw = ym.format(fmt);
            return raw.substring(0, 1).toUpperCase(Locale.getDefault()) + raw.substring(1);
        } catch (Exception e) {
            return ymStr;
        }
    }

    public static List<PaymentRecord> parsePayments(String json) {
        List<PaymentRecord> list = new ArrayList<PaymentRecord>();
        if (json == null || json.trim().isEmpty()) return list;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new PaymentRecord(
                        o.optString("date", ""),
                        o.optLong("amountKopecks", 0),
                        o.optString("currency", "BYN"),
                        o.optString("note", "Платёж от бухгалтера")
                ));
            }
        } catch (Exception ignored) {
        }
        return list;
    }
    public static String serializePayments(List<PaymentRecord> list) {
        JSONArray arr = new JSONArray();
        for (PaymentRecord p : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("date", p.date);
                o.put("amountKopecks", p.amountKopecks);
                o.put("currency", p.currency);
                o.put("note", p.note);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        return arr.toString();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}