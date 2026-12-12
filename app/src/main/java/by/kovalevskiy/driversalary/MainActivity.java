package by.kovalevskiy.driversalary;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import by.kovalevskiy.driversalary.databinding.ActivityMainBinding;
import by.kovalevskiy.driversalary.ui.ReceiptsFragment;
import by.kovalevskiy.driversalary.ui.SalaryFragment;
import by.kovalevskiy.driversalary.ui.TripsFragment;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (savedInstanceState == null) {
            openFragment(new TripsFragment());
        }

        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_trips) {
                openFragment(new TripsFragment());
                return true;
            } else if (id == R.id.nav_receipts) {
                openFragment(new ReceiptsFragment());
                return true;
            } else if (id == R.id.nav_salary) {
                openFragment(new SalaryFragment());
                return true;
            }
            return false;
        });
    }

    private void openFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .commit();
    }
}
