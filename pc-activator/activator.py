import os
import shutil
import subprocess
import threading
import tkinter as tk
from tkinter import filedialog, messagebox, scrolledtext

APP_PACKAGE = "com.k2erclone.app"
SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"


def find_adb() -> str:
    local_adb = os.path.join(os.path.dirname(os.path.abspath(__file__)), "adb.exe")
    if os.path.exists(local_adb):
        return local_adb
    found = shutil.which("adb")
    return found or "adb"


class ShizukuActivatorApp:
    def __init__(self, root: tk.Tk):
        self.root = root
        self.root.title("K2er Clone - PC ADB Shizuku Activator")
        self.root.geometry("620x460")
        self.root.configure(bg="#0F172A")

        self.adb = find_adb()

        title = tk.Label(
            root,
            text="K2er Clone • PC ADB Shizuku Activator",
            font=("Segoe UI", 14, "bold"),
            fg="#F8FAFC",
            bg="#0F172A",
        )
        title.pack(pady=(14, 4))

        self.status_lbl = tk.Label(
            root,
            text=f"ADB: {self.adb}",
            font=("Segoe UI", 9),
            fg="#94A3B8",
            bg="#0F172A",
        )
        self.status_lbl.pack(pady=(0, 10))

        btn_frame = tk.Frame(root, bg="#0F172A")
        btn_frame.pack(pady=6)

        self.btn_check = tk.Button(
            btn_frame,
            text="Kiểm tra thiết bị",
            command=lambda: self.run_async(self.check_devices),
            bg="#334155",
            fg="#F8FAFC",
            padx=12,
            pady=6,
            relief=tk.FLAT,
        )
        self.btn_check.grid(row=0, column=0, padx=6)

        self.btn_install = tk.Button(
            btn_frame,
            text="Cài APK K2er Clone",
            command=self.install_apk,
            bg="#2563EB",
            fg="#F8FAFC",
            padx=12,
            pady=6,
            relief=tk.FLAT,
        )
        self.btn_install.grid(row=0, column=1, padx=6)

        self.btn_activate = tk.Button(
            btn_frame,
            text="Kích hoạt Shizuku (1-Click)",
            command=lambda: self.run_async(self.activate_shizuku),
            bg="#16A34A",
            fg="#FFFFFF",
            font=("Segoe UI", 10, "bold"),
            padx=16,
            pady=6,
            relief=tk.FLAT,
        )
        self.btn_activate.grid(row=0, column=2, padx=6)

        self.log_box = scrolledtext.ScrolledText(
            root,
            width=72,
            height=18,
            bg="#020617",
            fg="#E2E8F0",
            font=("Consolas", 9),
            insertbackground="#E2E8F0",
        )
        self.log_box.pack(padx=14, pady=12, fill=tk.BOTH, expand=True)

        self.log("Sẵn sàng! Hãy cắm điện thoại đã bật USB Debugging và bấm 'Kích hoạt Shizuku (1-Click)'.")

    def log(self, msg: str):
        self.root.after(0, self._append_log, msg)

    def _append_log(self, msg: str):
        self.log_box.insert(tk.END, msg + "\n")
        self.log_box.see(tk.END)

    def run_async(self, fn):
        threading.Thread(target=fn, daemon=True).start()

    def run_cmd(self, args: list[str]) -> tuple[int, str]:
        try:
            proc = subprocess.run(
                [self.adb] + args,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                encoding="utf-8",
                errors="replace",
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            return proc.returncode, proc.stdout.strip()
        except FileNotFoundError:
            return 127, "Không tìm thấy 'adb'. Hãy cài Android Platform-Tools hoặc đặt adb.exe cùng thư mục này."

    def check_devices(self):
        self.log(">> Đang kiểm tra thiết bị ADB...")
        code, out = self.run_cmd(["devices", "-l"])
        self.log(out or "(trống)")
        if code == 127:
            return None
        lines = [ln for ln in out.splitlines()[1:] if ln.strip()]
        ready = [ln.split()[0] for ln in lines if "device" in ln.split()]
        if not ready:
            self.log("(!) Chưa thấy thiết bị ở trạng thái 'device'. Kiểm tra cáp USB & USB Debugging.")
            return None
        self.log(f"(+) Thiết bị sẵn sàng: {ready[0]}")
        return ready[0]

    def install_apk(self):
        apk_path = filedialog.askopenfilename(
            title="Chọn file APK K2er Clone",
            filetypes=[("Android APK", "*.apk")],
        )
        if not apk_path:
            return
        self.run_async(lambda: self._do_install(apk_path))

    def _do_install(self, apk_path: str):
        self.log(f">> Đang cài đặt: {apk_path}")
        code, out = self.run_cmd(["install", "-r", apk_path])
        self.log(out)
        if code == 0:
            self.log("(+) Cài APK thành công!")

    def activate_shizuku(self):
        serial = self.check_devices()
        if not serial:
            return

        # 1. Grant overlay permission to K2er Clone if installed
        self.log(f">> Cấp quyền Overlay cho {APP_PACKAGE}...")
        _, out = self.run_cmd(["-s", serial, "shell", "appops", "set", APP_PACKAGE, "SYSTEM_ALERT_WINDOW", "allow"])
        if out:
            self.log(out)

        # 2. Check if Shizuku is installed
        _, pkg_out = self.run_cmd(["-s", serial, "shell", "pm", "path", SHIZUKU_PACKAGE])
        if not pkg_out.startswith("package:"):
            self.log(f"(!) Chưa cài Shizuku ({SHIZUKU_PACKAGE}) trên điện thoại.")
            self.root.after(
                0,
                lambda: messagebox.showwarning(
                    "Thiếu Shizuku",
                    "Hãy cài ứng dụng Shizuku trên điện thoại trước, sau đó bấm kích hoạt lại.",
                ),
            )
            return

        # 3. Start Shizuku server via official start.sh
        self.log(">> Đang kích hoạt Shizuku server...")
        code, out = self.run_cmd(
            ["-s", serial, "shell", "sh", f"/sdcard/Android/data/{SHIZUKU_PACKAGE}/start.sh"]
        )
        self.log(out or "(done)")

        if code == 0:
            self.log("(+) Kích hoạt Shizuku thành công! Mở app K2er Clone trên điện thoại để cấp quyền & chơi.")
            self.run_cmd(["-s", serial, "shell", "monkey", "-p", APP_PACKAGE, "-c", "android.intent.category.LAUNCHER", "1"])
        else:
            self.log("(!) Nếu báo không tìm thấy start.sh, hãy mở app Shizuku trên điện thoại 1 lần rồi bấm lại.")


if __name__ == "__main__":
    root = tk.Tk()
    ShizukuActivatorApp(root)
    root.mainloop()
