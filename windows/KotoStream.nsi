; KotoStream NSIS Installer Script
; Creates a proper Windows installer with Start Menu, Desktop shortcuts, uninstaller

!define APP_NAME "KotoStream"
!define APP_VERSION "1.2.0"
!define APP_PUBLISHER "KotoStream"
!define APP_WEB_SITE "https://kotostream.dpdns.org"
!define APP_EXECUTABLE "KotoStream.exe"

; Modern UI
!include "MUI2.nsh"
!include "LogicLib.nsh"
!include "FileFunc.nsh"
!include "WinMessages.nsh"

; General settings
Name "${APP_NAME}"
OutFile "KotoStream-Setup-${APP_VERSION}-x64.exe"
InstallDir "$PROGRAMFILES64\${APP_NAME}"
InstallDirRegKey HKCU "Software\${APP_NAME}" "InstallDir"
RequestExecutionLevel admin
ShowInstDetails show

; Icon
Icon "..\Assets\KotoStream.ico"
UninstallIcon "..\Assets\KotoStream.ico"

; Modern UI Pages
!define MUI_ABORTWARNING
!define MUI_ICON "..\Assets\KotoStream.ico"
!define MUI_UNICON "..\Assets\KotoStream.ico"

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_LICENSE "..\LICENSE.txt"
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\${APP_EXECUTABLE}"
!define MUI_FINISHPAGE_RUN_NOTCHECKED
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_WELCOME
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_UNPAGE_FINISH

; Language
!insertmacro MUI_LANGUAGE "English"

; Variables
Var PreviousInstallDir
Var StartMenuFolder

Section "MainSection" SEC_MAIN
    SectionIn RO
    
    ; Set output path
    SetOutPath "$INSTDIR"
    
    ; Copy main executable
    File "..\releases\KotoStream-Windows-x64.exe"
    
    ; Rename to standard name
    Rename "$INSTDIR\KotoStream-Windows-x64.exe" "$INSTDIR\${APP_EXECUTABLE}"
    
    ; Write uninstaller
    WriteUninstaller "$INSTDIR\uninstall.exe"
    
    ; Write registry keys for uninstaller
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "DisplayName" "${APP_NAME}"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "UninstallString" "$INSTDIR\uninstall.exe"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "DisplayVersion" "${APP_VERSION}"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "Publisher" "${APP_PUBLISHER}"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "URLInfoAbout" "${APP_WEB_SITE}"
    WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "InstallLocation" "$INSTDIR"
    WriteRegDWORD HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "NoModify" 1
    WriteRegDWORD HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" \
        "NoRepair" 1
    
    ; Write our own registry for detection
    WriteRegStr HKCU "Software\${APP_NAME}" "InstallDir" "$INSTDIR"
    WriteRegStr HKCU "Software\${APP_NAME}" "Version" "${APP_VERSION}"
    
    ; Create Start Menu shortcuts
    CreateDirectory "$SMPROGRAMS\${APP_NAME}"
    CreateShortCut "$SMPROGRAMS\${APP_NAME}\${APP_NAME}.lnk" "$INSTDIR\${APP_EXECUTABLE}" "" "$INSTDIR\${APP_EXECUTABLE}" 0
    CreateShortCut "$SMPROGRAMS\${APP_NAME}\Uninstall.lnk" "$INSTDIR\uninstall.exe" "" "$INSTDIR\uninstall.exe" 0
    
    ; Create Desktop shortcut (user choice - handled in Finish page)
    ; We'll create it conditionally
    
    ; File associations (optional - for .kotos URLs if needed)
    
SectionEnd

Section "DesktopShortcut" SEC_DESKTOP
    CreateShortCut "$DESKTOP\${APP_NAME}.lnk" "$INSTDIR\${APP_EXECUTABLE}" "" "$INSTDIR\${APP_EXECUTABLE}" 0
    WriteRegDWORD HKCU "Software\${APP_NAME}" "DesktopShortcut" 1
SectionEnd

Section "StartMenuShortcut" SEC_STARTMENU
    ; Already created in main section
SectionEnd

; Uninstaller
Section "Uninstall"
    ; Remove Start Menu shortcuts
    Delete "$SMPROGRAMS\${APP_NAME}\${APP_NAME}.lnk"
    Delete "$SMPROGRAMS\${APP_NAME}\Uninstall.lnk"
    RMDir "$SMPROGRAMS\${APP_NAME}"
    
    ; Remove Desktop shortcut
    Delete "$DESKTOP\${APP_NAME}.lnk"
    
    ; Remove installed files
    Delete "$INSTDIR\${APP_EXECUTABLE}"
    Delete "$INSTDIR\uninstall.exe"
    
    ; Remove registry keys
    DeleteRegKey HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}"
    DeleteRegKey HKCU "Software\${APP_NAME}"
    
    ; Remove install directory
    RMDir "$INSTDIR"
    
SectionEnd

; Custom functions
Function .onInit
    ; Check for previous installation
    ReadRegStr $PreviousInstallDir HKCU "Software\${APP_NAME}" "InstallDir"
    StrCmp $PreviousInstallDir "" 0 +3
    ReadRegStr $PreviousInstallDir HKLM "Software\Microsoft\Windows\CurrentVersion\Uninstall\${APP_NAME}" "InstallLocation"
    StrCmp $PreviousInstallDir "" 0 +2
FunctionEnd

Function .onSelChange
    ; Enable/disable sections based on user selection
    !insertmacro StartRadioButtons $StartMenuFolder
        !insertmacro RadioButton ${SEC_STARTMENU}
        !insertmacro RadioButton ${SEC_DESKTOP}
    !insertmacro EndRadioButtons
FunctionEnd

Function WriteInstallDirToRegistry
    WriteRegStr HKCU "Software\${APP_NAME}" "InstallDir" "$INSTDIR"
FunctionEnd