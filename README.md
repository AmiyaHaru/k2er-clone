# K2er Clone (Android Keymapper + PC ADB Activator)

Dự án mẫu app ánh xạ phím/tay cầm/chuột giống **K2er**, gồm 2 phần:
1. **`android/`**: App Android (Kotlin) hỗ trợ **Shizuku** (`UserService` + `InputManager.injectInputEvent`) để bơm thao tác chạm đa điểm độ trễ thấp không cần root, kèm `OverlayService` kéo thả nút ảo & lưu profile theo game.
2. **`pc-activator/`**: Tool desktop trên PC (Python + Tkinter, có file chạy `.bat`) tự động phát hiện thiết bị qua **ADB**, cấp quyền overlay và kích hoạt **Shizuku** (hoặc daemon nội bộ) chỉ bằng 1 click.

## Cấu trúc thư mục
- `android/` — Source code Android (mở trực tiếp bằng Android Studio để build APK)
- `pc-activator/` — App PC tự động chạy ADB kích hoạt (`activator.py`, `run.bat`)

## Cách sử dụng nhanh

### 1. Build app Android
1. Mở thư mục `android/` bằng **Android Studio** (Giraffe trở lên, JDK 17).
2. Chờ Gradle sync xong.
3. Kết nối điện thoại (bật USB Debugging) và bấm **Run** hoặc build APK (`Build > Build APK(s)`).

### 2. Chạy PC Activator (giống K2er)
1. Cài Python 3.x và đảm bảo `adb` có trong `PATH` (hoặc đặt `adb.exe` cùng thư mục `pc-activator/`).
2. Cắm điện thoại bật **USB Debugging**.
3. Chạy `pc-activator/run.bat` (hoặc `python pc-activator/activator.py`).
4. Bấm **Kích hoạt ngay (1-Click)** để tự động:
   - Kiểm tra thiết bị ADB
   - Cấp quyền `SYSTEM_ALERT_WINDOW` (vẽ lên trên ứng dụng khác)
   - Kích hoạt **Shizuku** (nếu đã cài) hoặc chạy **InputDaemon** trực tiếp qua `app_process`.

## Đóng gói thành file `.exe` (tuỳ chọn)
```powershell
pip install pyinstaller
pyinstaller --onefile --windowed --name K2erCloneActivator pc-activator/activator.py
```
