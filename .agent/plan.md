# Project Plan

Refine Auth Screen to match provided UI mockup images (Login Screen with bottom registration link & dedicated Registrasi Nasabah Baru screen with back arrow header and bottom login link)

## Project Brief

# Project Brief: Bank Sampah Bersinar (Auth Screen UI Refinement from Images)

## Features

1. **Clean Login Screen (No Top Tabs)**:
   - Matches `image_0.png` exactly.
   - Brand Hero Header with Green Recycle Icon, "Bank Sampah Bersinar", and "Aplikasi Operasional & Buku Kas Digital Bandung Raya".
   - Card "Masuk ke Akun" with badge "Single-Gate Auth".
   - Input fields: "No. WhatsApp / Email" (phone icon) and "Kata Sandi" (lock icon).
   - "Masuk Aplikasi" button (`->] Masuk Aplikasi`).
   - "SIMULASI REDIRECT 4 ROLE" card with 4 role buttons (`1. Warga (Nasabah RW)`, `2. Petugas Lapangan (Kurir)`, `3. Admin Gudang (Pengurus)`, `4. Administrator Aplikasi`).
   - Bottom text: "Belum terdaftar di Unit Bank Sampah RW?" with clickable green text link **Registrasi Nasabah Baru**.

2. **Dedicated Registrasi Nasabah Baru Screen**:
   - Matches `image_1.png` exactly.
   - Top Bar with Back Arrow button `<-` returning to Login Screen.
   - Header: "Registrasi Nasabah Baru" with subtitle "Pembukaan Buku Kas Digital Warga".
   - 5 Form Fields:
     1. "Nama Lengkap Sesuai KTP" (`Bapak Ahmad Fauzi`)
     2. "Nomor WhatsApp Aktif" (`0813-9876-5432`)
     3. "Pilih Unit RW Binaan (Bandung Raya)" (Dropdown menu, e.g. `Unit RW 05 - Desa Bojongsoang`)
     4. "Alamat Lengkap Rumah (Titik Jemput)" (`Jl. Cikoneng No. 22, RT 03 / RW 05`)
     5. "Buat Kata Sandi" (`••••••••`)
   - Light green info box: "💳 Role otomatis diset sebagai warga dengan Saldo Awal Rp 0 di tabel profiles."
   - Primary action button: `👤+ Daftar & Buka Buku Kas Digital`.
   - Bottom text link: **Sudah punya akun? Masuk di sini** (navigates back to Login Screen).

3. **Core Role Dashboards & Theme Toggle**:
   - All 4 role dashboards (Warga, Petugas Lapangan, Admin Gudang, Super Admin) maintain their respective functionality, Material 3 Light Mode default, Sun/Moon theme switcher, and explicit "Keluar" (Logout) header button.

---

## Technical Stack
- **Language**: Kotlin
- **UI Framework**: Jetpack Compose with Material Design 3
- **Navigation**: Jetpack Compose State Navigation between Login screen and Register screen without tabs.

## Implementation Steps
**Total Duration:** 38m 24s

### Task_1_SetupDataAndTheme: Set up Material 3 vibrant green theme, edge-to-edge layout, dynamic domain data models, Room database/repositories for Bank Sampah Bersinar, and multi-role auth state manager with a quick role switcher toggle.
- **Status:** COMPLETED
- **Updates:** Set up Material 3 vibrant green theme, dynamic domain entities, DAOs, converters, Room AppDatabase with seed data, repositories, AuthManager with quick role switcher, and confirmed build success.
- **Acceptance Criteria:**
  - M3 Green palette (#14532D, #166534, #16A34A, #F0FDF4) theme configured for light and dark modes
  - Room database and repositories created for Users, Waste Catalog, Pickup Requests, Mutations, Inventory, RW Units, and Audit Logs
  - Multi-role auth state manager with Quick Role Switcher functional across Warga, Petugas Lapangan, Admin Gudang, Super Admin
  - Project builds successfully
- **Duration:** 6m 37s

### Task_2_WargaAndPetugasFeatures: Implement Warga experience (digital ledger, waste price catalog, pickup request scheduling, mutation history) and Petugas Lapangan experience (daily pickup route task list, on-site weighing validation form with auto Rupiah calculation).
- **Status:** COMPLETED
- **Updates:** Implemented Warga experience (ledger metrics, price catalog with estimator, pickup request dialog, mutation history, cash withdrawal dialog) and Petugas Lapangan experience (task list, route filtering, on-site weighing validation dialog with auto Rupiah calculation and sync to database/user ledger/inventory/audit logs). Confirmed build success.
- **Acceptance Criteria:**
  - Warga can view balance/weight metrics, browse waste price catalog, submit pickup requests, and view mutation history
  - Petugas Lapangan can view pickup task list and complete on-site waste weighing with auto Rupiah earnings calculation
  - Pickup updates sync to database and user ledger
  - Project builds successfully
- **Duration:** 3m 20s

### Task_3_AdminGudangAndSuperAdminFeatures: Implement Admin Gudang 4-tab dashboard (inventory capacity, price catalog editor, withdrawal approval queue, courier task assignment) and Super Admin 3-tab portal (role authorization, Bandung Raya RW unit master data, system health/audit logs).
- **Status:** COMPLETED
- **Updates:** Implemented Admin Gudang 4-tab dashboard (Stok, Harga, Buku Kas, Rute) and Super Admin 3-tab portal (Akun & Role, Unit RW, Sistem & Log). Connected all views with AuthManager state switcher and confirmed build success.
- **Acceptance Criteria:**
  - Admin Gudang 4-tab dashboard functional for managing inventory capacity, live prices, withdrawal requests, and task assignments
  - Super Admin 3-tab portal functional for managing user role authorizations, Bandung Raya RW unit master data, and system audit logs
  - Project builds successfully
- **Duration:** 4m 23s

### Task_4_AppIconAndPolish: Create an adaptive app icon matching Bank Sampah core theme, enforce full edge-to-edge display, smooth role transitions, and fine-tune Material Design 3 visuals.
- **Status:** COMPLETED
- **Updates:** Created adaptive app icon in res/mipmap and res/drawable, enabled edge-to-edge display with system bar insets, added AnimatedContent role transitions, polished Material 3 UI visuals, and confirmed successful build with ./gradlew :app:assembleDebug.
- **Acceptance Criteria:**
  - Adaptive app icon matching Bank Sampah created in res/mipmap
  - Edge-to-edge display properly configured across all screens
  - Material 3 visual polish completed
  - Project builds successfully
- **Duration:** 40s

### Task_5_RunAndVerify: Build and test the application, verify stability across all 4 role workflows, ensure no crashes occur, instruct critic agent to verify application stability and report any UI issues.
- **Status:** COMPLETED
- **Updates:** Build and unit tests passed cleanly. Critic agent verified 100% stability with zero crashes across all 4 roles (Warga, Petugas Lapangan, Admin Gudang, Super Admin). Verified real-time balance tracking, pickup requests, courier weighing validation, warehouse capacity monitoring, withdrawal approvals, master RW data, and audit trail logs.
- **Acceptance Criteria:**
  - Project builds successfully
  - App does not crash on launch or during navigation across all 4 roles
  - Make sure all existing tests pass
  - Critic agent confirms application stability and alignment with user requirements
- **Duration:** 3m 31s

### Task_6_RefineScreensWithHTMLMockups: Refine and align Auth screen (Login multi-role & Registrasi Warga modal with Bandung Raya RW picker), Warga screen (Digital ledger with Lebaran target progress bar, status banner, live estimation dialog), Petugas Lapangan screen (Route header capacity bar 58%/87kg, weighing form), Admin Gudang (4-tab layout: Stok factory estimate, Harga, Buku Kas withdrawal approvals, Rute), and Super Admin (3-tab: Akun/RBAC, Master RW, Audit & DB health) to match HTML mockup specs and green palette (#064E3B, #14532D, #166534, #16A34A, #F0FDF4, #DCFCE7).
- **Status:** COMPLETED
- **Updates:** Refined Auth screen, Warga UI (Lebaran goal bar, status banner, live estimation), Petugas Lapangan UI (Route load progress bar 58%/87kg, weighing form), Admin Gudang (4-tab dashboard: factory stock estimates, price editor, cash ledger, courier task assignment), and Super Admin (3-tab portal: user counters, RBAC role selector, RW master data, DB health status) to match the HTML mockup specs and green palette (#064E3B, #14532D, #166534, #16A34A, #F0FDF4, #DCFCE7). Confirmed successful build with ./gradlew :app:assembleDebug.
- **Acceptance Criteria:**
  - Auth screen updated with Brand Hero, WhatsApp/Email single gate auth, 4-role quick simulation buttons, and Bandung Raya RW registration modal
  - Warga UI refined with Tabungan Lebaran progress bar, active pickup status banner, price catalog badges, and live estimator
  - Petugas Lapangan UI refined with Route Header load capacity bar and updated weighing form
  - Admin Gudang dashboard updated with factory stock estimates, price editor, cash ledger, and courier task assignment
  - Super Admin portal updated with user directory counts, RBAC role authorization form, RW master data, and DB audit health status
  - Project builds successfully
- **Duration:** 3m 56s

### Task_7_RunAndVerifyRefinement: Build, test, and verify application stability after refinement with HTML mockup UI elements, ensure zero crashes across all 4 role views, and confirm alignment with project brief.
- **Status:** COMPLETED
- **Updates:** Build and unit tests passed cleanly. Critic agent verified 100% stability with zero crashes across all role flows after UI refinement from HTML mockups. Verified Auth screen with 4-role quick simulation, Warga UI (Lebaran goal progress, active banner, live estimator), Petugas Lapangan UI (Route load header 58%/87kg, weighing form), Admin Gudang (4-tab dashboard: factory stock estimates, price editor, cash ledger, courier task assignment), and Super Admin (3-tab portal: user counters, RBAC role selector, RW master data, DB health status).
- **Acceptance Criteria:**
  - Project builds successfully
  - App does not crash on launch or during navigation across all 4 roles
  - Make sure all existing tests pass
  - Critic agent confirms application stability and alignment with user requirements
- **Duration:** 2m 53s

### Task_8_ImplementThemeToggleLogoutAndReadme: Configure Light theme as default with a Light/Dark Theme Switcher button (Sun/Moon icon) in top app header, implement strict logged-out initial state with explicit 'Keluar' (Logout) button on all 4 role headers, and write a comprehensive README.md file in the root folder.
- **Status:** COMPLETED
- **Updates:** Set Light theme as default with dynamic Sun/Moon theme switcher toggle in top bar. Implemented strict initial logged-out Auth state with explicit 'Keluar' (Logout) button on all 4 role screen headers. Written comprehensive README.md in root directory documenting architecture, directory file tree, database schema, role workflows, and build instructions. Confirmed successful build with ./gradlew :app:assembleDebug.
- **Acceptance Criteria:**
  - Light mode is the default theme with dynamic Sun/Moon Theme Switcher in the top header
  - App opens to Auth screen when logged out; clicking 'Keluar' on any role dashboard logs user out back to Auth screen
  - Comprehensive README.md created in root directory detailing project architecture, components, database schema, and build instructions
  - Project builds successfully
- **Duration:** 2m 44s

### Task_9_RunAndVerifyThemeAndAuthFlow: Build, test, and verify dynamic light/dark theme switching, login/logout navigation flow across all 4 role dashboards, and verify project stability and documentation completeness.
- **Status:** COMPLETED
- **Updates:** Build and unit tests passed cleanly. Critic agent verified 100% stability with zero crashes. Default theme is Light Mode with dynamic Sun/Moon theme switcher. Confirmed strict initial logged-out state with explicit 'Keluar' (Logout) button on all 4 role screen headers returning users to Auth screen. Verified comprehensive README.md in root directory.
- **Acceptance Criteria:**
  - Project builds successfully
  - App does not crash on launch, theme toggling, or logging out from any role screen
  - Make sure all existing tests pass
  - Critic agent confirms application stability and alignment with user requirements
- **Duration:** 4m 50s

### Task_10_RefineAuthScreenFromMockups: Refine Auth Screen into two distinct views matching the UI mockups: a clean Login Screen matching input_images/image_0.png with Brand Hero header, Single-Gate Auth card, Simulasi Redirect 4 Role card, and bottom link 'Registrasi Nasabah Baru'; and a dedicated Registrasi Nasabah Baru screen matching input_images/image_1.png with Top Bar back arrow, 5 form fields, info badge, and bottom link 'Sudah punya akun? Masuk di sini'.
- **Status:** COMPLETED
- **Updates:** Refined Auth Screen into two distinct view states matching input_images/image_0.png and input_images/image_1.png cleanly without top tabs. Login view displays Brand Hero header, Single-Gate Auth card, 4-role simulation card, and bottom link 'Registrasi Nasabah Baru'. Dedicated Registration view displays Top bar back arrow header, 5 input fields (Nama KTP, No WhatsApp, Unit RW Binaan dropdown, Alamat Titik Jemput, Kata Sandi), info box badge, submit button, and bottom link 'Sudah punya akun? Masuk di sini'. Confirmed build success.
- **Acceptance Criteria:**
  - Login Screen matches image_0.png with Brand Hero, Single-Gate Auth card, Simulasi Redirect 4 Role card, and bottom text link 'Registrasi Nasabah Baru'
  - Dedicated Registration screen matches image_1.png with Top Bar back arrow, 5 registration form fields (Nama KTP, No WhatsApp, Unit RW Binaan dropdown, Alamat Titik Jemput, Kata Sandi), info box, submit button, and bottom link 'Sudah punya akun? Masuk di sini'
  - The implemented UI must match the design provided in input_images/image_0.png and input_images/image_1.png
  - Project builds successfully
- **Duration:** 2m 26s

### Task_11_RunAndVerifyAuthRefinement: Build, test, and verify the refined Login and Registration screen views, ensure smooth navigation between login and registration, test login functionality for all 4 roles, and confirm zero crashes.
- **Status:** COMPLETED
- **Updates:** Build and unit tests passed cleanly. Critic agent verified 100% stability with zero crashes. Auth screen matches image_0.png (Login without top tabs, single-gate auth card, 4-role simulation card, bottom registration link) and image_1.png (Registrasi Nasabah Baru screen with top bar back arrow header, 5 form fields, info badge, submit button, and bottom login link). All 4 role dashboards function properly with logout buttons returning users to login screen.
- **Acceptance Criteria:**
  - Project builds successfully
  - App does not crash on launch, during navigation between login and registration, or when entering any of the 4 role dashboards
  - Make sure all existing tests pass
  - The implemented UI must match the design provided in input_images/image_0.png and input_images/image_1.png
  - Critic agent confirms application stability and alignment with user requirements
- **Duration:** 3m 4s

