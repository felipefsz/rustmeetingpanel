; Meeting Panel installer (NSIS, free/open source — makensis).
; Per-user install in %LOCALAPPDATA%\Programs so the in-panel self-update can
; replace the exe beside itself without admin rights.
; Build: makensis -DVERSION=2.5.0 -DEXE=path\to\meetingpanel.exe packaging\meetingpanel.nsi
Unicode True
!include "MUI2.nsh"
!ifndef VERSION
  !define VERSION "0.0.0"
!endif
!ifndef EXE
  !define EXE "..\target\release\meetingpanel.exe"
!endif

Name "Meeting Panel"
; Icon + VERSIONINFO for the installer itself (SignPath signs both).
; Generate the icon first: python scripts/make-icon.py
!if /FileExists "meetingpanel.ico"
  !define MUI_ICON "meetingpanel.ico"
  !define MUI_UNICON "meetingpanel.ico"
!endif
VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "Meeting Panel"
VIAddVersionKey "FileDescription" "Meeting Panel installer"
VIAddVersionKey "CompanyName" "Meeting Panel"
VIAddVersionKey "LegalCopyright" "Copyright (c) Meeting Panel contributors. MIT License."
VIAddVersionKey "FileVersion" "${VERSION}.0"
OutFile "MeetingPanel-${VERSION}-setup.exe"
InstallDir "$LOCALAPPDATA\Programs\MeetingPanel"
RequestExecutionLevel user
SetCompressor /SOLID lzma

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "PortugueseBR"
!insertmacro MUI_LANGUAGE "English"

Section "Meeting Panel"
  SetOutPath "$INSTDIR"
  File "/oname=meetingpanel.exe" "${EXE}"
  WriteUninstaller "$INSTDIR\uninstall.exe"
  CreateShortcut "$DESKTOP\Meeting Panel.lnk" "$INSTDIR\meetingpanel.exe"
  CreateDirectory "$SMPROGRAMS\Meeting Panel"
  CreateShortcut "$SMPROGRAMS\Meeting Panel\Meeting Panel.lnk" "$INSTDIR\meetingpanel.exe"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\MeetingPanel" \
    "DisplayName" "Meeting Panel"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\MeetingPanel" \
    "DisplayVersion" "${VERSION}"
  ; Quoted: $INSTDIR may contain spaces (user name), an unquoted
  ; UninstallString is parsed ambiguously by Windows.
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\MeetingPanel" \
    "UninstallString" '"$INSTDIR\uninstall.exe"'
SectionEnd

; Autostart is opt-in inside the app only: the installer never enables
; it. Uninstall removes the entry if the operator had turned it on.
Section "Uninstall"
  ; Program only: storage/ and cache/ (operator data) stay untouched.
  Delete "$INSTDIR\meetingpanel.exe"
  Delete "$INSTDIR\meetingpanel.old.exe"
  Delete "$INSTDIR\meetingpanel.new.exe"
  Delete "$INSTDIR\uninstall.exe"
  Delete "$DESKTOP\Meeting Panel.lnk"
  Delete "$SMPROGRAMS\Meeting Panel\Meeting Panel.lnk"
  RMDir "$SMPROGRAMS\Meeting Panel"
  RMDir "$INSTDIR"
  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\MeetingPanel"
  DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Run" "MeetingPanel"
  DeleteRegValue HKCU "Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run" "MeetingPanel"
SectionEnd
