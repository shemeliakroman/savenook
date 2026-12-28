@echo off
cd /d "%~dp0"
set PY=py -3
where py >nul 2>nul || set PY=python
%PY% -m pip install -U -r requirements.txt pyinstaller==6.22.3 || exit /b 1
%PY% -m PyInstaller --noconfirm --clean --onefile --windowed ^
  --name "SaveNook" --icon icon.ico ^
  --add-data "icon.ico;." --add-data "icon.png;." --add-data "icons;icons" ^
  --add-data "desktop_ui.html;." --add-data "desktop_icons.js;." --add-data "desktop_fx.js;." ^
  --collect-data customtkinter ^
  --hidden-import desktop_app --hidden-import webview ^
  --collect-all webview --collect-all clr_loader --collect-all pythonnet ^
  --hidden-import yt_dlp_ejs --collect-data yt_dlp_ejs ^
  yt_downloader.py || exit /b 1
echo.
echo Done: dist\SaveNook.exe
