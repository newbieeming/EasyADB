; EasyADB Inno Setup 6 Installer Script
; Invoked by Gradle task :packageReleaseInnoSetup

#ifndef AppName
  #define AppName "EasyADB"
#endif
#ifndef AppVersion
  #define AppVersion "2.0.6"
#endif
#ifndef AppArch
  #define AppArch "x64"
#endif
#ifndef SourceDir
  #define SourceDir "..\..\build\compose\binaries\main-release\app\EasyADB"
#endif
#ifndef OutputDir
  #define OutputDir "..\..\build\compose\binaries\main-release\inno"
#endif
#ifndef AppIcon
  #define AppIcon "..\..\launcher\logo.ico"
#endif

[Setup]
; Stable GUID for clean in-place upgrades (leading "{{" escapes literal "{" in Inno Setup)
AppId={{E4A59D8F-9B6E-4C12-8A7E-5D2B7F8C3E1A}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher=EasyADB
AppPublisherURL=https://github.com/newbieeming/EasyADB
AppSupportURL=https://github.com/newbieeming/EasyADB/issues
AppUpdatesURL=https://github.com/newbieeming/EasyADB/releases
DefaultDirName={autopf}\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
PrivilegesRequired=admin
PrivilegesRequiredOverridesAllowed=dialog commandline
#if Ver >= 0x06030000
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#else
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
#endif
CloseApplications=force
CloseApplicationsFilter=EasyADB.exe
RestartApplications=no
AlwaysRestart=no
RestartIfNeededByRun=no
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
ShowLanguageDialog=auto
LanguageDetectionMethod=uilanguage
SetupIconFile={#AppIcon}
UninstallDisplayIcon={app}\{#AppName}.exe
UninstallDisplayName={#AppName}
OutputDir={#OutputDir}
OutputBaseFilename={#AppName}-{#AppVersion}-windows-{#AppArch}-setup

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"
Name: "chinesesimplified"; MessagesFile: "inno-langs\ChineseSimplified.isl"
Name: "chinesetraditional"; MessagesFile: "inno-langs\ChineseTraditional.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[InstallDelete]
; Clean obsolete JARs, runtime files, and any stale portable marker when upgrading in-place without touching user config (%USERPROFILE%\.easyAdb)
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: files; Name: "{app}\.portable"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#AppName}"; Filename: "{app}\{#AppName}.exe"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppName}.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\{#AppName}.exe"; Description: "{cm:LaunchProgram,{#StringChange(AppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent

[Code]
function FindPriorMsiProductCode(RootKey: Integer): String;
var
  UninstallPath: String;
  SubKeys: TArrayOfString;
  I: Integer;
  SubKeyPath, DisplayName: String;
  WinInstaller: Cardinal;
begin
  Result := '';
  UninstallPath := 'Software\Microsoft\Windows\CurrentVersion\Uninstall';
  if not RegGetSubkeyNames(RootKey, UninstallPath, SubKeys) then
    Exit;
  for I := 0 to GetArrayLength(SubKeys) - 1 do
  begin
    SubKeyPath := UninstallPath + '\' + SubKeys[I];
    if RegQueryDWordValue(RootKey, SubKeyPath, 'WindowsInstaller', WinInstaller) and (WinInstaller = 1) then
    begin
      if RegQueryStringValue(RootKey, SubKeyPath, 'DisplayName', DisplayName) and (CompareText(DisplayName, '{#AppName}') = 0) then
      begin
        Result := SubKeys[I];
        Exit;
      end;
    end;
  end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  MsiCode: String;
  ResultCode: Integer;
begin
  Result := '';
  NeedsRestart := False;
  // Cleanly migrate any prior MSI registration in the same scope before writing Inno Setup files
  // so Windows Installed Apps does not retain duplicate entries whose uninstallation would delete shared files.
  if IsAdminInstallMode then
    MsiCode := FindPriorMsiProductCode(HKLM)
  else
    MsiCode := FindPriorMsiProductCode(HKCU);
  if MsiCode <> '' then
  begin
    Log('Migrating prior MSI installation: ' + MsiCode);
    Exec('msiexec.exe', '/x ' + MsiCode + ' /qn /norestart REBOOT=ReallySuppress MSIRESTARTMANAGERCONTROL=Disable MSIFASTINSTALL=7', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
    Log('Prior MSI uninstall exit code: ' + IntToStr(ResultCode));
  end;
end;
