"""Pure-ctypes Win32 helpers for live window icons, system tray, drag-and-drop, and power actions."""
import ctypes
from ctypes import wintypes
import os
import re
import subprocess
import threading

IS_WIN = os.name == "nt"
NO_WINDOW = 0x08000000 if IS_WIN else 0

_WM_SETICON = 0x0080
_ICON_SMALL = 0
_ICON_BIG = 1
_IMAGE_ICON = 1
_LR_LOADFROMFILE = 0x0010
_LR_DEFAULTSIZE = 0x0040

_WM_DROPFILES = 0x0233
_GWLP_WNDPROC = -4
_WM_DESTROY = 0x0002
_WM_CLOSE = 0x0010
_WM_USER = 0x0400
_WM_TRAY = _WM_USER + 20
_WM_LBUTTONDBLCLK = 0x0203
_WM_RBUTTONUP = 0x0205
_WM_CONTEXTMENU = 0x007B

_NIM_ADD = 0x00000000
_NIM_MODIFY = 0x00000001
_NIM_DELETE = 0x00000002
_NIF_MESSAGE = 0x00000001
_NIF_ICON = 0x00000002
_NIF_TIP = 0x00000004

_TPM_RIGHTBUTTON = 0x0002
_TPM_RETURNCMD = 0x0100
_TPM_NONOTIFY = 0x0080
_MF_STRING = 0x0000
_MF_SEPARATOR = 0x0800

_ID_OPEN = 1001
_ID_PLAY_PAUSE = 1002
_ID_NEXT = 1003
_ID_EXIT = 1004


if IS_WIN:
    _user32 = ctypes.windll.user32
    _kernel32 = ctypes.windll.kernel32
    _shell32 = ctypes.windll.shell32
    _LRESULT = ctypes.c_ssize_t

    _user32.LoadImageW.argtypes = [wintypes.HINSTANCE, wintypes.LPCWSTR, wintypes.UINT, ctypes.c_int, ctypes.c_int, wintypes.UINT]
    _user32.LoadImageW.restype = wintypes.HANDLE
    _user32.LoadIconW.argtypes = [wintypes.HINSTANCE, ctypes.c_void_p]
    _user32.LoadIconW.restype = wintypes.HICON
    _user32.DestroyIcon.argtypes = [wintypes.HICON]
    _user32.DestroyIcon.restype = wintypes.BOOL
    _user32.SendMessageW.argtypes = [wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM]
    _user32.SendMessageW.restype = _LRESULT
    _user32.PostMessageW.argtypes = [wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM]
    _user32.PostMessageW.restype = wintypes.BOOL
    _user32.DefWindowProcW.argtypes = [wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM]
    _user32.DefWindowProcW.restype = _LRESULT
    _user32.CreatePopupMenu.argtypes = []
    _user32.CreatePopupMenu.restype = wintypes.HMENU
    _user32.AppendMenuW.argtypes = [wintypes.HMENU, wintypes.UINT, ctypes.c_size_t, wintypes.LPCWSTR]
    _user32.AppendMenuW.restype = wintypes.BOOL
    _user32.TrackPopupMenu.argtypes = [wintypes.HMENU, wintypes.UINT, ctypes.c_int, ctypes.c_int, ctypes.c_int, wintypes.HWND, ctypes.c_void_p]
    _user32.TrackPopupMenu.restype = wintypes.BOOL
    _user32.DestroyMenu.argtypes = [wintypes.HMENU]
    _user32.DestroyMenu.restype = wintypes.BOOL
    _user32.SetForegroundWindow.argtypes = [wintypes.HWND]
    _user32.SetForegroundWindow.restype = wintypes.BOOL
    _user32.CreateWindowExW.argtypes = [
        wintypes.DWORD, wintypes.LPCWSTR, wintypes.LPCWSTR, wintypes.DWORD,
        ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_int,
        wintypes.HWND, wintypes.HMENU, wintypes.HINSTANCE, wintypes.LPVOID,
    ]
    _user32.CreateWindowExW.restype = wintypes.HWND
    _user32.DestroyWindow.argtypes = [wintypes.HWND]
    _user32.DestroyWindow.restype = wintypes.BOOL
    _user32.GetMessageW.argtypes = [ctypes.POINTER(wintypes.MSG), wintypes.HWND, wintypes.UINT, wintypes.UINT]
    _user32.GetMessageW.restype = ctypes.c_int
    _user32.TranslateMessage.argtypes = [ctypes.POINTER(wintypes.MSG)]
    _user32.DispatchMessageW.argtypes = [ctypes.POINTER(wintypes.MSG)]
    _kernel32.GetModuleHandleW.argtypes = [wintypes.LPCWSTR]
    _kernel32.GetModuleHandleW.restype = wintypes.HMODULE
    _shell32.DragAcceptFiles.argtypes = [wintypes.HWND, wintypes.BOOL]
    _shell32.DragQueryFileW.argtypes = [wintypes.HANDLE, wintypes.UINT, wintypes.LPWSTR, wintypes.UINT]
    _shell32.DragQueryFileW.restype = wintypes.UINT
    _shell32.DragFinish.argtypes = [wintypes.HANDLE]


def _top_hwnd(tk_root):
    if not IS_WIN:
        return 0
    try:
        tk_root.update_idletasks()
        hwnd = int(tk_root.wm_frame(), 16)
        if hwnd:
            return hwnd
    except Exception:
        pass
    try:
        return int(tk_root.winfo_id())
    except Exception:
        return 0


def set_window_icon(tk_root, ico_path):
    """Apply .ico to titlebar and taskbar immediately."""
    ico = str(ico_path)
    if not os.path.exists(ico):
        return False
    try:
        tk_root.iconbitmap(ico)
    except Exception:
        pass
    if not IS_WIN:
        return False
    try:
        hwnd = _top_hwnd(tk_root)
        if not hwnd:
            return False
        user32 = ctypes.windll.user32
        h_small = user32.LoadImageW(None, ico, _IMAGE_ICON, 16, 16, _LR_LOADFROMFILE)
        h_big = user32.LoadImageW(None, ico, _IMAGE_ICON, 48, 48, _LR_LOADFROMFILE)
        if h_small:
            user32.SendMessageW(hwnd, _WM_SETICON, _ICON_SMALL, h_small)
        if h_big:
            user32.SendMessageW(hwnd, _WM_SETICON, _ICON_BIG, h_big)
        return True
    except Exception:
        return False


def trigger_power_action(action):
    """Execute 'sleep' or 'shutdown' safely on Windows."""
    if not IS_WIN:
        return False
    if action == "sleep":
        try:
            rc = ctypes.windll.powrprof.SetSuspendState(0, 0, 0)
            if rc:
                return True
        except Exception:
            pass
        try:
            subprocess.Popen(
                ["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"],
                creationflags=NO_WINDOW,
            )
            return True
        except Exception:
            return False
    if action == "shutdown":
        try:
            subprocess.Popen(["shutdown", "/s", "/t", "0"], creationflags=NO_WINDOW)
            return True
        except Exception:
            return False
    return False


if IS_WIN:
    class _NOTIFYICONDATAW(ctypes.Structure):
        _fields_ = [
            ("cbSize", wintypes.DWORD),
            ("hWnd", wintypes.HWND),
            ("uID", wintypes.UINT),
            ("uFlags", wintypes.UINT),
            ("uCallbackMessage", wintypes.UINT),
            ("hIcon", wintypes.HICON),
            ("szTip", wintypes.WCHAR * 128),
            ("dwState", wintypes.DWORD),
            ("dwStateMask", wintypes.DWORD),
            ("szInfo", wintypes.WCHAR * 256),
            ("uVersion", wintypes.UINT),
            ("szInfoTitle", wintypes.WCHAR * 64),
            ("dwInfoFlags", wintypes.DWORD),
        ]

    _WNDPROC = ctypes.WINFUNCTYPE(ctypes.c_ssize_t, wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM)

    class _WNDCLASSEXW(ctypes.Structure):
        _fields_ = [
            ("cbSize", wintypes.UINT),
            ("style", wintypes.UINT),
            ("lpfnWndProc", _WNDPROC),
            ("cbClsExtra", ctypes.c_int),
            ("cbWndExtra", ctypes.c_int),
            ("hInstance", wintypes.HINSTANCE),
            ("hIcon", wintypes.HICON),
            ("hCursor", wintypes.HANDLE),
            ("hbrBackground", wintypes.HBRUSH),
            ("lpszMenuName", wintypes.LPCWSTR),
            ("lpszClassName", wintypes.LPCWSTR),
            ("hIconSm", wintypes.HICON),
        ]

    class _POINT(ctypes.Structure):
        _fields_ = [("x", ctypes.c_long), ("y", ctypes.c_long)]


class WinTray:
    """Lightweight pure-ctypes Windows system tray icon with context menu."""

    def __init__(self, ico_path, tooltip="SaveNook", labels=None, on_open=None, on_play_pause=None, on_next=None, on_exit=None):
        self.ico_path = str(ico_path)
        self.tooltip = tooltip
        self.labels = labels or {
            "open": "Open SaveNook",
            "play_pause": "Play / Pause",
            "next": "Next",
            "exit": "Exit",
        }
        self.on_open = on_open
        self.on_play_pause = on_play_pause
        self.on_next = on_next
        self.on_exit = on_exit
        self._thread = None
        self._hwnd = 0
        self._hicon = 0
        self._ready = threading.Event()
        self._running = False
        self._wndproc_ref = None

    def start(self):
        if not IS_WIN or self._running:
            return False
        self._running = True
        self._ready.clear()
        self._thread = threading.Thread(target=self._loop, daemon=True)
        self._thread.start()
        return self._ready.wait(timeout=2.0)

    def update_labels(self, labels):
        self.labels = dict(labels)

    def update_icon(self, ico_path):
        self.ico_path = str(ico_path)
        if not IS_WIN or not self._hwnd:
            return
        try:
            user32 = ctypes.windll.user32
            shell32 = ctypes.windll.shell32
            new_icon = user32.LoadImageW(None, self.ico_path, _IMAGE_ICON, 32, 32, _LR_LOADFROMFILE)
            if not new_icon:
                return
            nid = _NOTIFYICONDATAW()
            nid.cbSize = ctypes.sizeof(_NOTIFYICONDATAW)
            nid.hWnd = self._hwnd
            nid.uID = 1
            nid.uFlags = _NIF_ICON
            nid.hIcon = new_icon
            shell32.Shell_NotifyIconW(_NIM_MODIFY, ctypes.byref(nid))
            old_icon = self._hicon
            self._hicon = new_icon
            if old_icon:
                try:
                    user32.DestroyIcon(old_icon)
                except Exception:
                    pass
        except Exception:
            pass

    def stop(self):
        if not IS_WIN:
            return
        self._running = False
        hwnd = self._hwnd
        if hwnd:
            try:
                ctypes.windll.user32.PostMessageW(hwnd, _WM_CLOSE, 0, 0)
            except Exception:
                pass
        if self._thread and self._thread.is_alive() and self._thread is not threading.current_thread():
            self._thread.join(timeout=1.5)
        self._hwnd = 0

    def _show_menu(self, hwnd):
        user32 = ctypes.windll.user32
        menu = user32.CreatePopupMenu()
        if not menu:
            return
        try:
            user32.AppendMenuW(menu, _MF_STRING, _ID_OPEN, self.labels.get("open", "Open SaveNook"))
            user32.AppendMenuW(menu, _MF_SEPARATOR, 0, None)
            user32.AppendMenuW(menu, _MF_STRING, _ID_PLAY_PAUSE, self.labels.get("play_pause", "Play / Pause"))
            user32.AppendMenuW(menu, _MF_STRING, _ID_NEXT, self.labels.get("next", "Next"))
            user32.AppendMenuW(menu, _MF_SEPARATOR, 0, None)
            user32.AppendMenuW(menu, _MF_STRING, _ID_EXIT, self.labels.get("exit", "Exit"))

            pt = _POINT()
            user32.GetCursorPos(ctypes.byref(pt))
            user32.SetForegroundWindow(hwnd)
            cmd = user32.TrackPopupMenu(
                menu,
                _TPM_RIGHTBUTTON | _TPM_RETURNCMD | _TPM_NONOTIFY,
                pt.x,
                pt.y,
                0,
                hwnd,
                None,
            )
            user32.PostMessageW(hwnd, 0, 0, 0)
            if cmd == _ID_OPEN and self.on_open:
                self.on_open()
            elif cmd == _ID_PLAY_PAUSE and self.on_play_pause:
                self.on_play_pause()
            elif cmd == _ID_NEXT and self.on_next:
                self.on_next()
            elif cmd == _ID_EXIT and self.on_exit:
                self.on_exit()
        finally:
            user32.DestroyMenu(menu)

    def _loop(self):
        user32 = ctypes.windll.user32
        kernel32 = ctypes.windll.kernel32
        shell32 = ctypes.windll.shell32
        hinst = kernel32.GetModuleHandleW(None)
        cls_name = f"SaveNookTray_{os.getpid()}"

        def wndproc(hwnd, msg, wparam, lparam):
            if msg == _WM_TRAY:
                ev = lparam & 0xFFFF
                if ev == _WM_LBUTTONDBLCLK and self.on_open:
                    self.on_open()
                elif ev in (_WM_RBUTTONUP, _WM_CONTEXTMENU):
                    self._show_menu(hwnd)
                return 0
            if msg == _WM_CLOSE:
                nid = _NOTIFYICONDATAW()
                nid.cbSize = ctypes.sizeof(_NOTIFYICONDATAW)
                nid.hWnd = hwnd
                nid.uID = 1
                shell32.Shell_NotifyIconW(_NIM_DELETE, ctypes.byref(nid))
                if self._hicon:
                    try:
                        user32.DestroyIcon(self._hicon)
                    except Exception:
                        pass
                    self._hicon = 0
                user32.DestroyWindow(hwnd)
                return 0
            if msg == _WM_DESTROY:
                user32.PostQuitMessage(0)
                return 0
            return user32.DefWindowProcW(hwnd, msg, wparam, lparam)

        self._wndproc_ref = _WNDPROC(wndproc)
        wc = _WNDCLASSEXW()
        wc.cbSize = ctypes.sizeof(_WNDCLASSEXW)
        wc.lpfnWndProc = self._wndproc_ref
        wc.hInstance = hinst
        wc.lpszClassName = cls_name
        user32.RegisterClassExW(ctypes.byref(wc))

        hwnd = user32.CreateWindowExW(0, cls_name, cls_name, 0, 0, 0, 0, 0, None, None, hinst, None)
        self._hwnd = hwnd
        if not hwnd:
            self._ready.set()
            return

        hicon = user32.LoadImageW(None, self.ico_path, _IMAGE_ICON, 32, 32, _LR_LOADFROMFILE | _LR_DEFAULTSIZE)
        if not hicon:
            hicon = user32.LoadIconW(None, 32512)
        self._hicon = hicon

        nid = _NOTIFYICONDATAW()
        nid.cbSize = ctypes.sizeof(_NOTIFYICONDATAW)
        nid.hWnd = hwnd
        nid.uID = 1
        nid.uFlags = _NIF_MESSAGE | _NIF_ICON | _NIF_TIP
        nid.uCallbackMessage = _WM_TRAY
        nid.hIcon = hicon
        nid.szTip = self.tooltip[:127]
        shell32.Shell_NotifyIconW(_NIM_ADD, ctypes.byref(nid))
        self._ready.set()

        msg = wintypes.MSG()
        while user32.GetMessageW(ctypes.byref(msg), None, 0, 0) > 0:
            user32.TranslateMessage(ctypes.byref(msg))
            user32.DispatchMessageW(ctypes.byref(msg))


def _extract_url_from_shortcut(path):
    try:
        with open(path, "r", encoding="utf-8", errors="replace") as f:
            for line in f:
                if line.strip().lower().startswith("url="):
                    u = line.strip()[4:].strip()
                    if u.startswith(("http://", "https://")):
                        return u
    except Exception:
        pass
    return None


def install_file_and_url_drop(tk_root, on_urls, on_files):
    """Enable OLE IDropTarget (browser address-bar URLs, text, .url, media files) with WM_DROPFILES fallback."""
    if not IS_WIN:
        return None
    ole_obj = _install_ole_drop_target(tk_root, on_urls, on_files)
    if ole_obj is not None:
        return ole_obj
    return _install_wm_dropfiles(tk_root, on_urls, on_files)


def _install_ole_drop_target(tk_root, on_urls, on_files):
    """Pure-ctypes COM IDropTarget supporting CF_UNICODETEXT, UniformResourceLocatorW, and CF_HDROP."""
    try:
        hwnd = _top_hwnd(tk_root)
        if not hwnd:
            return None
        ole32 = ctypes.windll.ole32
        user32 = ctypes.windll.user32
        shell32 = ctypes.windll.shell32
        kernel32 = ctypes.windll.kernel32

        ole32.OleInitialize.argtypes = [ctypes.c_void_p]
        ole32.OleInitialize.restype = ctypes.c_long
        ole32.RegisterDragDrop.argtypes = [wintypes.HWND, ctypes.c_void_p]
        ole32.RegisterDragDrop.restype = ctypes.c_long
        ole32.RevokeDragDrop.argtypes = [wintypes.HWND]
        ole32.RevokeDragDrop.restype = ctypes.c_long
        ole32.ReleaseStgMedium.argtypes = [ctypes.c_void_p]
        user32.RegisterClipboardFormatW.argtypes = [wintypes.LPCWSTR]
        user32.RegisterClipboardFormatW.restype = wintypes.UINT
        kernel32.GlobalLock.argtypes = [ctypes.c_void_p]
        kernel32.GlobalLock.restype = ctypes.c_void_p
        kernel32.GlobalUnlock.argtypes = [ctypes.c_void_p]
        kernel32.GlobalUnlock.restype = wintypes.BOOL
        kernel32.GlobalSize.argtypes = [ctypes.c_void_p]
        kernel32.GlobalSize.restype = ctypes.c_size_t

        ole32.OleInitialize(None)
        ole32.RevokeDragDrop(hwnd)

        _CF_UNICODETEXT = 13
        _CF_HDROP = 15
        _DVASPECT_CONTENT = 1
        _TYMED_HGLOBAL = 1
        _DROPEFFECT_NONE = 0
        _DROPEFFECT_COPY = 1
        _DROPEFFECT_LINK = 4
        _S_OK = 0
        _CF_URL_W = user32.RegisterClipboardFormatW("UniformResourceLocatorW")

        class _FORMATETC(ctypes.Structure):
            _fields_ = [
                ("cfFormat", wintypes.WORD),
                ("ptd", ctypes.c_void_p),
                ("dwAspect", wintypes.DWORD),
                ("lindex", ctypes.c_long),
                ("tymed", wintypes.DWORD),
            ]

        class _STGMEDIUM(ctypes.Structure):
            _fields_ = [
                ("tymed", wintypes.DWORD),
                ("hGlobal", ctypes.c_void_p),
                ("pUnkForRelease", ctypes.c_void_p),
            ]

        class _POINTL(ctypes.Structure):
            _fields_ = [("x", ctypes.c_long), ("y", ctypes.c_long)]

        _GetDataFn = ctypes.WINFUNCTYPE(ctypes.c_long, ctypes.c_void_p, ctypes.POINTER(_FORMATETC), ctypes.POINTER(_STGMEDIUM))

        def _read_data_obj(p_data_obj):
            if not p_data_obj:
                return [], []
            vtbl = ctypes.cast(p_data_obj, ctypes.POINTER(ctypes.POINTER(ctypes.c_void_p))).contents
            get_data = _GetDataFn(vtbl[3])  # IDataObject::GetData is vtable index 3
            urls = []
            files = []

            def _fetch_unicode(cf):
                fe = _FORMATETC(cf, None, _DVASPECT_CONTENT, -1, _TYMED_HGLOBAL)
                med = _STGMEDIUM()
                if get_data(p_data_obj, ctypes.byref(fe), ctypes.byref(med)) == 0 and med.hGlobal:
                    try:
                        ptr = kernel32.GlobalLock(med.hGlobal)
                        if ptr:
                            try:
                                return ctypes.wstring_at(ptr)
                            finally:
                                kernel32.GlobalUnlock(med.hGlobal)
                    finally:
                        ole32.ReleaseStgMedium(ctypes.byref(med))
                return None

            for cf in (_CF_URL_W, _CF_UNICODETEXT):
                if not cf:
                    continue
                txt = _fetch_unicode(cf)
                if txt:
                    found = re.findall(r"https?://[^\s<>\"']+", txt)
                    if found:
                        for u in found:
                            if u not in urls:
                                urls.append(u.strip())
                        break

            fe_h = _FORMATETC(_CF_HDROP, None, _DVASPECT_CONTENT, -1, _TYMED_HGLOBAL)
            med_h = _STGMEDIUM()
            if get_data(p_data_obj, ctypes.byref(fe_h), ctypes.byref(med_h)) == 0 and med_h.hGlobal:
                try:
                    count = shell32.DragQueryFileW(med_h.hGlobal, 0xFFFFFFFF, None, 0)
                    buf = ctypes.create_unicode_buffer(1024)
                    for i in range(count):
                        n = shell32.DragQueryFileW(med_h.hGlobal, i, buf, 1024)
                        if n <= 0:
                            continue
                        p = buf.value
                        if p.lower().endswith(".url"):
                            u = _extract_url_from_shortcut(p)
                            if u and u not in urls:
                                urls.append(u)
                        elif re.match(r"^https?://", p, re.I):
                            if p not in urls:
                                urls.append(p)
                        else:
                            files.append(p)
                finally:
                    ole32.ReleaseStgMedium(ctypes.byref(med_h))
            return urls, files

        _QI = ctypes.WINFUNCTYPE(ctypes.c_long, ctypes.c_void_p, ctypes.c_void_p, ctypes.POINTER(ctypes.c_void_p))
        _AR = ctypes.WINFUNCTYPE(wintypes.ULONG, ctypes.c_void_p)
        _DE = ctypes.WINFUNCTYPE(ctypes.c_long, ctypes.c_void_p, ctypes.c_void_p, wintypes.DWORD, _POINTL, ctypes.POINTER(wintypes.DWORD))
        _DO = ctypes.WINFUNCTYPE(ctypes.c_long, ctypes.c_void_p, wintypes.DWORD, _POINTL, ctypes.POINTER(wintypes.DWORD))
        _DL = ctypes.WINFUNCTYPE(ctypes.c_long, ctypes.c_void_p)

        _IID_IUnknown = bytes.fromhex("0000000000000000c000000000000046")
        _IID_IDropTarget = bytes.fromhex("2201000000000000c000000000000046")  # 00000122-0000-0000-C000-000000000046 LE
        # Correct little-endian bytes for {00000122-0000-0000-C000-000000000046}
        _IID_IDropTarget = (ctypes.c_byte * 16).from_buffer_copy(bytes.fromhex("2201000000000000c000000000000046"))
        _IID_IUnknown_b = bytes.fromhex("0000000000000000c000000000000046")
        _IID_IDropTarget_b = bytes.fromhex("2201000000000000c000000000000046")
        del _IID_IUnknown, _IID_IDropTarget

        state = {"ref": 1}

        class _Vtbl(ctypes.Structure):
            _fields_ = [
                ("QueryInterface", _QI),
                ("AddRef", _AR),
                ("Release", _AR),
                ("DragEnter", _DE),
                ("DragOver", _DO),
                ("DragLeave", _DL),
                ("Drop", _DE),
            ]

        class _DropObj(ctypes.Structure):
            _fields_ = [("lpVtbl", ctypes.POINTER(_Vtbl))]

        def qi(this, riid, ppv):
            if not riid or not ppv:
                return -2147467261  # E_POINTER
            got = ctypes.string_at(riid, 16)
            if got in (_IID_IUnknown_b, _IID_IDropTarget_b):
                state["ref"] += 1
                ppv[0] = this
                return _S_OK
            ppv[0] = None
            return -2147467262  # E_NOINTERFACE

        def add_ref(_this):
            state["ref"] += 1
            return state["ref"]

        def release(_this):
            state["ref"] = max(0, state["ref"] - 1)
            return state["ref"]

        def drag_enter(_this, _data_obj, _key, _pt, pdw_effect):
            if pdw_effect:
                eff = pdw_effect[0]
                pdw_effect[0] = _DROPEFFECT_COPY if (eff & _DROPEFFECT_COPY) else (_DROPEFFECT_LINK if (eff & _DROPEFFECT_LINK) else _DROPEFFECT_NONE)
            return _S_OK

        def drag_over(_this, _key, _pt, pdw_effect):
            if pdw_effect:
                eff = pdw_effect[0]
                pdw_effect[0] = _DROPEFFECT_COPY if (eff & _DROPEFFECT_COPY) else (_DROPEFFECT_LINK if (eff & _DROPEFFECT_LINK) else _DROPEFFECT_NONE)
            return _S_OK

        def drag_leave(_this):
            return _S_OK

        def on_drop(_this, data_obj, _key, _pt, pdw_effect):
            try:
                urls, files = _read_data_obj(data_obj)
                if urls and on_urls:
                    tk_root.after(0, lambda _u=urls: on_urls(_u))
                if files and on_files:
                    tk_root.after(0, lambda _f=files: on_files(_f))
                if pdw_effect:
                    pdw_effect[0] = _DROPEFFECT_COPY if (urls or files) else _DROPEFFECT_NONE
            except Exception:
                if pdw_effect:
                    pdw_effect[0] = _DROPEFFECT_NONE
            return _S_OK

        vtbl = _Vtbl(
            _QI(qi), _AR(add_ref), _AR(release),
            _DE(drag_enter), _DO(drag_over), _DL(drag_leave), _DE(on_drop),
        )
        obj = _DropObj(ctypes.pointer(vtbl))
        hr = ole32.RegisterDragDrop(hwnd, ctypes.byref(obj))
        if hr != 0:
            return None
        # Also keep WM_DROPFILES hook inactive; OLE handles CF_HDROP too
        return (obj, vtbl, state, hwnd)
    except Exception:
        return None


def _install_wm_dropfiles(tk_root, on_urls, on_files):
    """Fallback WM_DROPFILES hook (local media + .url shortcuts)."""
    if not IS_WIN:
        return None
    try:
        hwnd = _top_hwnd(tk_root)
        if not hwnd:
            return None
        user32 = ctypes.windll.user32
        shell32 = ctypes.windll.shell32

        if ctypes.sizeof(ctypes.c_void_p) == 8:
            get_wnd_long = user32.GetWindowLongPtrW
            set_wnd_long = user32.SetWindowLongPtrW
        else:
            get_wnd_long = user32.GetWindowLongW
            set_wnd_long = user32.SetWindowLongW

        get_wnd_long.restype = ctypes.c_ssize_t
        get_wnd_long.argtypes = [wintypes.HWND, ctypes.c_int]
        set_wnd_long.restype = ctypes.c_ssize_t
        set_wnd_long.argtypes = [wintypes.HWND, ctypes.c_int, ctypes.c_ssize_t]
        call_wnd_proc = user32.CallWindowProcW
        call_wnd_proc.restype = ctypes.c_ssize_t
        call_wnd_proc.argtypes = [ctypes.c_ssize_t, wintypes.HWND, wintypes.UINT, wintypes.WPARAM, wintypes.LPARAM]

        old_proc = get_wnd_long(hwnd, _GWLP_WNDPROC)
        shell32.DragAcceptFiles(hwnd, True)

        def drop_proc(h, msg, wparam, lparam):
            if msg == _WM_DROPFILES:
                try:
                    hdrop = wparam
                    count = shell32.DragQueryFileW(hdrop, 0xFFFFFFFF, None, 0)
                    urls = []
                    files = []
                    buf = ctypes.create_unicode_buffer(1024)
                    for i in range(count):
                        n = shell32.DragQueryFileW(hdrop, i, buf, 1024)
                        if n <= 0:
                            continue
                        p = buf.value
                        if p.lower().endswith(".url"):
                            u = _extract_url_from_shortcut(p)
                            if u:
                                urls.append(u)
                        elif re.match(r"^https?://", p, re.I):
                            urls.append(p)
                        else:
                            files.append(p)
                    shell32.DragFinish(hdrop)
                    if urls and on_urls:
                        tk_root.after(0, lambda _u=urls: on_urls(_u))
                    if files and on_files:
                        tk_root.after(0, lambda _f=files: on_files(_f))
                except Exception:
                    pass
                return 0
            return call_wnd_proc(old_proc, h, msg, wparam, lparam)

        proc_ref = _WNDPROC(drop_proc)
        set_wnd_long(hwnd, _GWLP_WNDPROC, ctypes.cast(proc_ref, ctypes.c_void_p).value)
        return proc_ref  # caller must keep reference alive!
    except Exception:
        return None
