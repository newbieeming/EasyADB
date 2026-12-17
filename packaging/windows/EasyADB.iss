; EasyADB Inno Setup 6 Installer Script
; Invoked by Gradle task :packageReleaseInnoSetup

#ifndef AppName
  #define AppName "EasyADB"
#endif
#ifndef AppVersion
  #define AppVersion "2.0.7"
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
DefaultDirName={code:GetDefaultInstallDir}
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

[CustomMessages]
english.MsiMigrationRequiresAdmin=A previous system-wide MSI installation of EasyADB was detected. Please re-run this installer and choose "Install for all users" (Administrator) to upgrade cleanly.
english.MsiMigrationUninstallFailed=Failed to uninstall the previous MSI version of EasyADB (exit code %1). Please close EasyADB or uninstall it from Windows Installed Apps and try again.
english.MsiMigrationPendingReboot=Uninstalling the previous MSI version of EasyADB left locked files pending removal on restart. Please restart Windows and run this installer again to finish upgrading safely.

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
function IsHexChar(C: Char): Boolean;
begin
  Result := ((C >= '0') and (C <= '9')) or
            ((C >= 'A') and (C <= 'F')) or
            ((C >= 'a') and (C <= 'f'));
end;

function IsGuidProductCode(const S: String): Boolean;
var
  I: Integer;
begin
  Result := False;
  if Length(S) <> 38 then
    Exit;
  if (S[1] <> '{') or (S[38] <> '}') then
    Exit;
  for I := 2 to 37 do
  begin
    if (I = 10) or (I = 15) or (I = 20) or (I = 25) then
    begin
      if S[I] <> '-' then
        Exit;
    end
    else if not IsHexChar(S[I]) then
      Exit;
  end;
  Result := True;
end;

function StripQuotes(const S: String): String;
begin
  Result := Trim(S);
  while (Length(Result) >= 2) and (Result[1] = '"') and (Result[Length(Result)] = '"') do
    Result := Trim(Copy(Result, 2, Length(Result) - 2));
end;

procedure AppendUniqueString(var Arr: TArrayOfString; const Value: String);
var
  I, Len: Integer;
begin
  Len := GetArrayLength(Arr);
  for I := 0 to Len - 1 do
  begin
    if CompareText(Arr[I], Value) = 0 then
      Exit;
  end;
  SetArrayLength(Arr, Len + 1);
  Arr[Len] := Value;
end;

function IsVerifiedEasyAdbMsiEntry(RootKey: Integer; const SubKeyPath, ProductCode: String; var InstallLoc: String): Boolean;
var
  WinInstaller: Cardinal;
  DisplayName, UninstallStr, Publisher, RawLoc: String;
begin
  Result := False;
  InstallLoc := '';
  if (not RegQueryDWordValue(RootKey, SubKeyPath, 'WindowsInstaller', WinInstaller)) or (WinInstaller <> 1) then
    Exit;
  if not RegQueryStringValue(RootKey, SubKeyPath, 'DisplayName', DisplayName) then
    Exit;
  if CompareText(Trim(DisplayName), '{#AppName}') <> 0 then
    Exit;
  if RegQueryStringValue(RootKey, SubKeyPath, 'UninstallString', UninstallStr) then
  begin
    if Pos(AnsiUppercase(ProductCode), AnsiUppercase(UninstallStr)) = 0 then
      Exit;
  end;
  if RegQueryStringValue(RootKey, SubKeyPath, 'InstallLocation', RawLoc) then
    RawLoc := RemoveBackslashUnlessRoot(StripQuotes(RawLoc))
  else
    RawLoc := '';

  if (RawLoc <> '') and DirExists(RawLoc) then
  begin
    // Confirm the install directory genuinely belongs to an EasyADB jpackage installation.
    if not (FileExists(RawLoc + '\{#AppName}.exe') or FileExists(RawLoc + '\app\{#AppName}.cfg')) then
      Exit;
    InstallLoc := RawLoc;
    Result := True;
    Exit;
  end;

  // Fallback when InstallLocation is missing or already removed: accept known EasyADB/jpackage publishers only.
  if RegQueryStringValue(RootKey, SubKeyPath, 'Publisher', Publisher) then
  begin
    Publisher := Trim(Publisher);
    if (CompareText(Publisher, '{#AppName}') = 0) or (CompareText(Publisher, 'Unknown') = 0) then
      Result := True;
  end;
end;

procedure CollectPriorMsiInRoot(RootKey: Integer; var Codes: TArrayOfString; var Locations: TArrayOfString; var FirstLocation: String);
var
  UninstallPath: String;
  SubKeys: TArrayOfString;
  I: Integer;
  SubKeyPath, Loc: String;
begin
  UninstallPath := 'Software\Microsoft\Windows\CurrentVersion\Uninstall';
  if not RegGetSubkeyNames(RootKey, UninstallPath, SubKeys) then
    Exit;
  for I := 0 to GetArrayLength(SubKeys) - 1 do
  begin
    if not IsGuidProductCode(SubKeys[I]) then
      Continue;
    SubKeyPath := UninstallPath + '\' + SubKeys[I];
    if IsVerifiedEasyAdbMsiEntry(RootKey, SubKeyPath, SubKeys[I], Loc) then
    begin
      AppendUniqueString(Codes, SubKeys[I]);
      if Loc <> '' then
      begin
        AppendUniqueString(Locations, Loc);
        if FirstLocation = '' then
          FirstLocation := Loc;
      end;
    end;
  end;
end;

procedure CollectPriorMsiInScope(AdminScope: Boolean; var Codes: TArrayOfString; var Locations: TArrayOfString; var FirstLocation: String);
begin
  if AdminScope then
  begin
    if IsWin64 then
    begin
      CollectPriorMsiInRoot(HKLM64, Codes, Locations, FirstLocation);
      CollectPriorMsiInRoot(HKLM32, Codes, Locations, FirstLocation);
    end
    else
      CollectPriorMsiInRoot(HKLM, Codes, Locations, FirstLocation);
  end
  else
  begin
    if IsWin64 then
    begin
      CollectPriorMsiInRoot(HKCU64, Codes, Locations, FirstLocation);
      CollectPriorMsiInRoot(HKCU32, Codes, Locations, FirstLocation);
    end
    else
      CollectPriorMsiInRoot(HKCU, Codes, Locations, FirstLocation);
  end;
end;

function GetDefaultInstallDir(Param: String): String;
var
  Codes, Locations: TArrayOfString;
  MsiLocation: String;
begin
  SetArrayLength(Codes, 0);
  SetArrayLength(Locations, 0);
  MsiLocation := '';
  CollectPriorMsiInScope(IsAdminInstallMode, Codes, Locations, MsiLocation);
  if MsiLocation <> '' then
  begin
    Log('Inheriting prior MSI install directory: ' + MsiLocation);
    Result := MsiLocation;
  end
  else
    Result := ExpandConstant('{autopf}\{#AppName}');
end;

function EscapePowerShellSingleQuoted(const S: String): String;
begin
  Result := S;
  StringChangeEx(Result, '''', '''''', True);
end;

procedure StopRunningEasyAdbInDirs(const TargetDirs: TArrayOfString);
var
  PsExe, DirList, CleanDir, PsCmd: String;
  I, ResultCode: Integer;
begin
  // PrepareToInstall runs before Inno Setup CloseApplications. Terminate only EasyADB.exe instances
  // running from the target MSI / install directories so portable or unrelated instances are untouched
  // and old MSI files are never locked and queued in PendingFileRenameOperations.
  DirList := '';
  for I := 0 to GetArrayLength(TargetDirs) - 1 do
  begin
    CleanDir := RemoveBackslashUnlessRoot(Trim(TargetDirs[I]));
    if CleanDir = '' then
      Continue;
    if CleanDir[Length(CleanDir)] <> '\' then
      CleanDir := CleanDir + '\';
    if DirList <> '' then
      DirList := DirList + ',';
    DirList := DirList + '''' + EscapePowerShellSingleQuoted(CleanDir) + '''';
  end;
  if DirList = '' then
    Exit;

  PsExe := ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe');
  PsCmd := '$dirs=@(' + DirList + ');' +
    '$procs=Get-Process -Name ''{#AppName}'' -ErrorAction SilentlyContinue|Where-Object{$p=$_.Path;$p -and ($dirs|Where-Object{$p.StartsWith($_,[StringComparison]::OrdinalIgnoreCase)})};' +
    'if($procs){$procs|ForEach-Object{$null=$_.CloseMainWindow()};Start-Sleep -Milliseconds 800;' +
    '$procs=Get-Process -Name ''{#AppName}'' -ErrorAction SilentlyContinue|Where-Object{$p=$_.Path;$p -and ($dirs|Where-Object{$p.StartsWith($_,[StringComparison]::OrdinalIgnoreCase)})};' +
    'if($procs){$procs|Stop-Process -Force -ErrorAction SilentlyContinue;Start-Sleep -Milliseconds 600}}';
  if Exec(PsExe, '-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -Command "' + PsCmd + '"', '', SW_HIDE, ewWaitUntilTerminated, ResultCode) then
    Log('Scoped EasyADB process shutdown exit code: ' + IntToStr(ResultCode))
  else
    Log('Could not launch PowerShell for scoped EasyADB shutdown');
end;

function HasPendingFileRenameForDirs(const TargetDirs: TArrayOfString): Boolean;
var
  PendingOps, UpperOps, CleanDir: String;
  I: Integer;
begin
  Result := False;
  if not RegQueryMultiStringValue(HKLM, 'SYSTEM\CurrentControlSet\Control\Session Manager', 'PendingFileRenameOperations', PendingOps) then
    Exit;
  if PendingOps = '' then
    Exit;
  UpperOps := AnsiUppercase(PendingOps);
  for I := 0 to GetArrayLength(TargetDirs) - 1 do
  begin
    CleanDir := RemoveBackslashUnlessRoot(Trim(TargetDirs[I]));
    if CleanDir = '' then
      Continue;
    if CleanDir[Length(CleanDir)] <> '\' then
      CleanDir := CleanDir + '\';
    if Pos(AnsiUppercase(CleanDir), UpperOps) > 0 then
    begin
      Log('Detected PendingFileRenameOperations targeting directory: ' + CleanDir);
      Result := True;
      Exit;
    end;
  end;
end;

function UninstallMsiProductCode(const MsiCode: String): Integer;
var
  MsiExecExe, Params: String;
  Attempt, ResultCode: Integer;
  Launched: Boolean;
begin
  MsiExecExe := ExpandConstant('{sys}\msiexec.exe');
  Params := '/x ' + MsiCode + ' /qn /norestart REBOOT=ReallySuppress MSIRESTARTMANAGERCONTROL=Disable MSIFASTINSTALL=7';
  Result := -1;
  for Attempt := 1 to 3 do
  begin
    ResultCode := -1;
    Launched := Exec(MsiExecExe, Params, '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
    if not Launched then
    begin
      Log('Failed to launch msiexec.exe for ' + MsiCode);
      Result := -1;
      Exit;
    end;
    Result := ResultCode;
    Log('Prior MSI uninstall ' + MsiCode + ' attempt ' + IntToStr(Attempt) + ' exit code: ' + IntToStr(ResultCode));
    if ResultCode <> 1618 then
      Exit;
    if Attempt < 3 then
      Sleep(2000);
  end;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  HklmCodes, HklmLocations, Codes, Locations: TArrayOfString;
  UnusedLoc, AppDir: String;
  I, ResultCode: Integer;
  SawPendingRebootCode: Boolean;
begin
  Result := '';
  NeedsRestart := False;
  SetArrayLength(HklmCodes, 0);
  SetArrayLength(HklmLocations, 0);
  SetArrayLength(Codes, 0);
  SetArrayLength(Locations, 0);
  UnusedLoc := '';
  SawPendingRebootCode := False;

  // If a system-wide (HKLM) MSI exists and the user launched non-admin mode, guide them to install
  // for all users (Administrator) instead of leaving duplicate MSI + Inno installations behind.
  if not IsAdminInstallMode then
  begin
    CollectPriorMsiInScope(True, HklmCodes, HklmLocations, UnusedLoc);
    if GetArrayLength(HklmCodes) > 0 then
    begin
      Log('Blocked non-admin install because a system-wide HKLM MSI installation is present.');
      Result := CustomMessage('MsiMigrationRequiresAdmin');
      Exit;
    end;
  end;

  // Strictly match current privilege scope (admin mode reads HKLM only, never untrusted HKCU)
  // before uninstalling prior MSI registrations.
  CollectPriorMsiInScope(IsAdminInstallMode, Codes, Locations, UnusedLoc);

  if GetArrayLength(Codes) > 0 then
  begin
    AppDir := RemoveBackslashUnlessRoot(ExpandConstant('{app}'));
    if AppDir <> '' then
      AppendUniqueString(Locations, AppDir);
    StopRunningEasyAdbInDirs(Locations);
    for I := 0 to GetArrayLength(Codes) - 1 do
    begin
      Log('Migrating prior MSI installation: ' + Codes[I]);
      ResultCode := UninstallMsiProductCode(Codes[I]);
      if ResultCode = 3010 then
        SawPendingRebootCode := True
      else if (ResultCode <> 0) and (ResultCode <> 1605) then
      begin
        Result := FmtMessage(CustomMessage('MsiMigrationUninstallFailed'), [IntToStr(ResultCode)]);
        Exit;
      end;
    end;
    if SawPendingRebootCode and HasPendingFileRenameForDirs(Locations) then
    begin
      Result := CustomMessage('MsiMigrationPendingReboot');
      Exit;
    end;
  end;
end;
