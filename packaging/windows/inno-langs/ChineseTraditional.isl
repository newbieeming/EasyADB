; *** Inno Setup 6 Traditional Chinese messages for EasyADB ***

[LangOptions]
LanguageName=繁體中文
LanguageID=$0404
LanguageCodePage=0
DialogFontName=Microsoft JhengHei UI
DialogFontSize=9
WelcomeFontName=Microsoft JhengHei UI
WelcomeFontSize=12
TitleFontName=Microsoft JhengHei UI
TitleFontSize=29
CopyrightFontName=Microsoft JhengHei UI
CopyrightFontSize=9

[Messages]
; *** Application titles
SetupAppTitle=安裝
SetupWindowTitle=安裝 - %1
UninstallAppTitle=解除安裝
UninstallAppFullTitle=%1 解除安裝

; *** Misc. common
InformationTitle=資訊
ConfirmTitle=確認
ErrorTitle=錯誤

; *** SetupLdr messages
SetupLdrStartupMessage=這將會安裝 %1。是否要繼續？
LdrCannotCreateTemp=無法建立暫存檔案，安裝已中止。
LdrCannotExecTemp=無法在暫存目錄中執行檔案，安裝已中止。
HelpTextNote=

; *** Startup error messages
LastErrorMessage=%1.%n%n錯誤 %2: %3
SetupFileMissing=安裝目錄中遺失檔案 %1。請解決此問題或取得新的程式複本。
SetupFileCorrupt=安裝檔案已損毀。請取得新的程式複本。
SetupFileCorruptOrWrongVer=安裝檔案已損毀，或與此版本的安裝程式不相容。請取得新的程式複本。
InvalidParameter=命令列中傳遞了無效的參數:%n%n%1
SetupAlreadyRunning=安裝程式已在執行中。
WindowsVersionNotSupported=此程式不支援您電腦上執行的 Windows 版本。
WindowsServicePackRequired=此程式需要 %1 Service Pack %2 或更新版本。
NotOnThisPlatform=此程式無法在 %1 上執行。
OnlyOnThisPlatform=此程式必須在 %1 上執行。
OnlyOnTheseArchitectures=此程式只能安裝在針對下列處理器架構設計的 Windows 版本上:%n%n%1
WinVersionTooLowError=此程式需要 %1 版本 %2 或更新版本。
WinVersionTooHighError=此程式無法安裝在 %1 版本 %2 或更新版本上。
AdminPrivilegesRequired=安裝此程式時必須以系統管理員身分登入。
PowerUserPrivilegesRequired=安裝此程式時必須以系統管理員或 Power Users 群組成員身分登入。
SetupAppRunningError=安裝程式偵測到 %1 正在執行中。%n%n請先關閉其所有執行個體，然後按一下「確定」繼續，或按一下「取消」結束。
UninstallAppRunningError=解除安裝程式偵測到 %1 正在執行中。%n%n請先關閉其所有執行個體，然後按一下「確定」繼續，或按一下「取消」結束。

; *** Startup questions
PrivilegesRequiredOverrideTitle=選取安裝模式
PrivilegesRequiredOverrideInstruction=選取安裝模式
PrivilegesRequiredOverrideText1=%1 可以為所有使用者安裝（需要系統管理員權限），或僅為您安裝。
PrivilegesRequiredOverrideText2=%1 可以僅為您安裝，或為所有使用者安裝（需要系統管理員權限）。
PrivilegesRequiredOverrideAllUsers=為所有使用者安裝(&A)
PrivilegesRequiredOverrideAllUsersRecommended=為所有使用者安裝(&A)（建議）
PrivilegesRequiredOverrideCurrentUser=僅為我安裝(&M)
PrivilegesRequiredOverrideCurrentUserRecommended=僅為我安裝(&M)（建議）

; *** Misc. errors
ErrorCreatingDir=安裝程式無法建立目錄「%1」
ErrorTooManyFilesInDir=無法在目錄「%1」中建立檔案，因為該目錄中的檔案過多

; *** Setup common messages
ExitSetupTitle=結束安裝
ExitSetupMessage=安裝尚未完成。如果現在結束，將不會安裝此程式。%n%n您可以稍後再次執行安裝程式以完成安裝。%n%n要結束安裝嗎？
AboutSetupMenuItem=關於安裝程式(&A)...
AboutSetupTitle=關於安裝程式
AboutSetupMessage=%1 版本 %2%n%3%n%n%1 首頁:%n%4
AboutSetupNote=
TranslatorNote=

; *** Buttons
ButtonBack=< 上一步(&B)
ButtonNext=下一步(&N) >
ButtonInstall=安裝(&I)
ButtonOK=確定
ButtonCancel=取消
ButtonYes=是(&Y)
ButtonYesToAll=全部皆是(&A)
ButtonNo=否(&N)
ButtonNoToAll=全部皆否(&O)
ButtonFinish=完成(&F)
ButtonBrowse=瀏覽(&B)...
ButtonWizardBrowse=瀏覽(&R)...
ButtonNewFolder=新增資料夾(&M)

; *** "Select Language" dialog messages
SelectLanguageTitle=選取安裝語言
SelectLanguageLabel=選取安裝期間要使用的語言。

; *** Common wizard text
ClickNext=按一下「下一步」繼續，或按一下「取消」結束安裝。
BeveledLabel=
BrowseDialogTitle=瀏覽資料夾
BrowseDialogLabel=在下列清單中選取資料夾，然後按一下「確定」。
NewFolderName=新增資料夾

; *** "Welcome" wizard page
WelcomeLabel1=歡迎使用 [name] 安裝精靈
WelcomeLabel2=這將在您的電腦上安裝 [name/ver]。%n%n建議您在繼續之前先關閉所有其他應用程式。

; *** "Password" wizard page
WizardPassword=密碼
PasswordLabel1=此安裝受密碼保護。
PasswordLabel3=請輸入密碼，然後按一下「下一步」繼續。密碼區分大小寫。
PasswordEditLabel=密碼(&P):
IncorrectPassword=您輸入的密碼不正確，請重試。

; *** "License Agreement" wizard page
WizardLicense=授權合約
LicenseLabel=繼續之前，請先閱讀下列重要資訊。
LicenseLabel3=請閱讀下列授權合約。您必須先接受此合約的條款，才能繼續安裝。
LicenseAccepted=我同意此合約(&A)
LicenseNotAccepted=我不同意此合約(&D)

; *** "Information" wizard pages
WizardInfoBefore=資訊
InfoBeforeLabel=繼續之前，請先閱讀下列重要資訊。
InfoBeforeClickLabel=準備好繼續安裝時，請按一下「下一步」。
WizardInfoAfter=資訊
InfoAfterLabel=繼續之前，請先閱讀下列重要資訊。
InfoAfterClickLabel=準備好繼續安裝時，請按一下「下一步」。

; *** "User Information" wizard page
WizardUserInfo=使用者資訊
UserInfoDesc=請輸入您的資訊。
UserInfoName=使用者名稱(&U):
UserInfoOrg=組織(&O):
UserInfoSerial=序號(&S):
UserInfoNameRequired=您必須輸入名稱。

; *** "Select Destination Location" wizard page
WizardSelectDir=選取目標位置
SelectDirDesc=[name] 應該安裝在何處？
SelectDirLabel3=安裝程式會將 [name] 安裝到下列資料夾中。
SelectDirBrowseLabel=若要繼續，請按一下「下一步」。如果想選取其他資料夾，請按一下「瀏覽」。
DiskSpaceGBLabel=至少需要 [gb] GB 的可用磁碟空間。
DiskSpaceMBLabel=至少需要 [mb] MB 的可用磁碟空間。
CannotInstallToNetworkDrive=安裝程式無法安裝到網路磁碟機。
CannotInstallToUNCPath=安裝程式無法安裝到 UNC 路徑。
InvalidPath=您必須輸入包含磁碟機代號的完整路徑；例如:%n%nC:\APP%n%n或下列格式的 UNC 路徑:%n%n\\server\share
InvalidDrive=您選取的磁碟機或 UNC 共用不存在或無法存取。請選取其他位置。
DiskSpaceWarningTitle=磁碟空間不足
DiskSpaceWarning=安裝程式至少需要 %1 KB 可用空間才能安裝，但選取的磁碟機僅剩 %2 KB 可用空間。%n%n是否仍要繼續？
DirNameTooLong=資料夾名稱或路徑過長。
InvalidDirName=資料夾名稱無效。
BadDirName32=資料夾名稱不能包含下列任何字元:%n%n%1
DirExistsTitle=資料夾已存在
DirExists=資料夾:%n%n%1%n%n已存在。是否仍要安裝到該資料夾？
DirDoesntExistTitle=資料夾不存在
DirDoesntExist=資料夾:%n%n%1%n%n不存在。是否要建立該資料夾？

; *** "Select Components" wizard page
WizardSelectComponents=選取元件
SelectComponentsDesc=應安裝哪些元件？
SelectComponentsLabel2=選取您要安裝的元件，取消選取您不想安裝的元件。準備好繼續時按一下「下一步」。
FullInstallation=完整安裝
CompactInstallation=精簡安裝
CustomInstallation=自訂安裝
NoUninstallWarningTitle=元件已存在
NoUninstallWarning=安裝程式偵測到您的電腦上已安裝下列元件:%n%n%1%n%n取消選取這些元件並不會將其解除安裝。%n%n是否仍要繼續？
ComponentSize1=%1 KB
ComponentSize2=%1 MB
ComponentsDiskSpaceGBLabel=目前選取項目至少需要 [gb] GB 的磁碟空間。
ComponentsDiskSpaceMBLabel=目前選取項目至少需要 [mb] MB 的磁碟空間。

; *** "Select Additional Tasks" wizard page
WizardSelectTasks=選取附加工作
SelectTasksDesc=應執行哪些附加工作？
SelectTasksLabel2=選取安裝 [name] 時要執行的附加工作，然後按一下「下一步」。

; *** "Select Start Menu Folder" wizard page
WizardSelectProgramGroup=選取「開始」功能表資料夾
SelectStartMenuFolderDesc=安裝程式應該在何處放置程式的捷徑？
SelectStartMenuFolderLabel3=安裝程式會在下列「開始」功能表資料夾中建立程式的捷徑。
SelectStartMenuFolderBrowseLabel=若要繼續，請按一下「下一步」。如果想選取其他資料夾，請按一下「瀏覽」。
MustEnterGroupName=您必須輸入資料夾名稱。
GroupNameTooLong=資料夾名稱或路徑過長。
InvalidGroupName=資料夾名稱無效。
BadGroupName=資料夾名稱不能包含下列任何字元:%n%n%1
NoProgramGroupCheck2=不要建立「開始」功能表資料夾(&D)

; *** "Ready to Install" wizard page
WizardReady=準備安裝
ReadyLabel1=安裝程式現在已準備好在您的電腦上開始安裝 [name]。
ReadyLabel2a=按一下「安裝」繼續此安裝，如果想檢視或變更任何設定，請按一下「上一步」。
ReadyLabel2b=按一下「安裝」繼續此安裝。
ReadyMemoUserInfo=使用者資訊:
ReadyMemoDir=目標位置:
ReadyMemoType=安裝類型:
ReadyMemoComponents=選取的元件:
ReadyMemoGroup=「開始」功能表資料夾:
ReadyMemoTasks=附加工作:

; *** "Preparing to Install" wizard page
WizardPreparing=正在準備安裝
PreparingDesc=安裝程式正在準備於您的電腦上安裝 [name]。
PreviousInstallNotCompleted=先前程式的安裝尚未完成。您需要重新啟動電腦以完成該安裝。%n%n重新啟動電腦後，請再次執行安裝程式以完成 [name] 的安裝。
CannotContinue=安裝程式無法繼續。請按一下「取消」結束。
ApplicationsFound=下列應用程式正在使用安裝程式需要更新的檔案。建議您允許安裝程式自動關閉這些應用程式。
ApplicationsFound2=下列應用程式正在使用安裝程式需要更新的檔案。建議您允許安裝程式自動關閉這些應用程式。安裝完成後，安裝程式將嘗試重新啟動這些應用程式。
CloseApplications=自動關閉應用程式(&A)
DontCloseApplications=不要關閉應用程式(&D)
ErrorCloseApplications=安裝程式無法自動關閉所有應用程式。建議您在繼續之前先關閉所有使用安裝程式需要更新檔案的應用程式。
PrepareToInstallNeedsRestart=安裝程式必須重新啟動您的電腦。重新啟動電腦後，請再次執行安裝程式以完成 [name] 的安裝。%n%n是否立即重新啟動？

; *** "Installing" wizard page
WizardInstalling=正在安裝
InstallingLabel=請等待安裝程式在您的電腦上安裝 [name]。

; *** "Setup Completed" wizard page
FinishedHeadingLabel=[name] 安裝精靈已完成
FinishedLabelNoIcons=安裝程式已在您的電腦上完成 [name] 的安裝。
FinishedLabel=安裝程式已在您的電腦上完成 [name] 的安裝。您可以透過選取已安裝的捷徑來啟動該應用程式。
ClickFinish=按一下「完成」結束安裝程式。
FinishedRestartLabel=若要完成 [name] 的安裝，安裝程式必須重新啟動您的電腦。是否立即重新啟動？
FinishedRestartMessage=若要完成 [name] 的安裝，安裝程式必須重新啟動您的電腦。%n%n是否立即重新啟動？
ShowReadmeCheck=是，我要檢視讀我檔案
YesRadio=是，立即重新啟動電腦(&Y)
NoRadio=否，稍後手動重新啟動電腦(&N)
RunEntryExec=執行 %1
RunEntryShellExec=檢視 %1

; *** "Setup Needs the Next Disk" stuff
ChangeDiskTitle=安裝程式需要下一張磁片
SelectDiskLabel2=請插入磁片 %1，然後按一下「確定」。%n%n如果可以在下面顯示的資料夾以外的資料夾中找到此磁片上的檔案，請輸入正確路徑或按一下「瀏覽」。
PathLabel=路徑(&P):
FileNotInDir2=檔案「%1」無法在「%2」中找到。請插入正確的磁片或選取其他資料夾。
SelectDirectoryLabel=請指定下一張磁片的位置。

; *** Installation phase messages
SetupAborted=安裝尚未完成。%n%n請解決此問題並重新執行安裝程式。
AbortRetryIgnoreSelectAction=選取動作
AbortRetryIgnoreRetry=重試(&T)
AbortRetryIgnoreIgnore=略過錯誤並繼續(&I)
AbortRetryIgnoreCancel=取消安裝

; *** Installation status messages
StatusClosingApplications=正在關閉應用程式...
StatusCreateDirs=正在建立目錄...
StatusExtractFiles=正在解壓縮檔案...
StatusCreateIcons=正在建立捷徑...
StatusCreateIniEntries=正在建立 INI 項目...
StatusCreateRegistryEntries=正在建立登錄項目...
StatusRegisterFiles=正在註冊檔案...
StatusSavingUninstall=正在儲存解除安裝資訊...
StatusRunProgram=正在完成安裝...
StatusRestartingApplications=正在重新啟動應用程式...
StatusRollback=正在復原變更...

; *** Misc. errors
ErrorInternal2=內部錯誤: %1
ErrorFunctionFailedNoCode=%1 失敗
ErrorFunctionFailed=%1 失敗；代碼 %2
ErrorFunctionFailedWithMessage=%1 失敗；代碼 %2。%n%3
ErrorExecutingProgram=無法執行檔案:%n%1

; *** Registry errors
ErrorRegOpenKey=開啟登錄機碼時發生錯誤:%n%1\%2
ErrorRegCreateKey=建立登錄機碼時發生錯誤:%n%1\%2
ErrorRegWriteKey=寫入登錄機碼時發生錯誤:%n%1\%2

; *** INI errors
ErrorIniEntry=在檔案「%1」中建立 INI 項目時發生錯誤。

; *** File copying errors
FileAbortRetryIgnoreSkipNotRecommended=略過此檔案(&S)（不建議）
FileAbortRetryIgnoreIgnoreNotRecommended=略過錯誤並繼續(&I)（不建議）
SourceIsCorrupted=來源檔案已損毀
SourceDoesntExist=來源檔案「%1」不存在
ExistingFileReadOnly2=無法取代現有檔案，因為其標記為唯讀。
ExistingFileReadOnlyRetry=移除唯讀屬性並重試(&R)
ExistingFileReadOnlyKeepExisting=保留現有檔案(&K)
ErrorReadingExistingDest=嘗試讀取現有檔案時發生錯誤:
ErrorChangingAttr=嘗試變更現有檔案的屬性時發生錯誤:
ErrorCreatingTemp=嘗試在目標目錄中建立檔案時發生錯誤:
ErrorReadingSource=嘗試讀取來源檔案時發生錯誤:
ErrorCopying=嘗試複製檔案時發生錯誤:
ErrorReplacingExistingFile=嘗試取代現有檔案時發生錯誤:
ErrorRestartReplace=RestartReplace 失敗:
ErrorRenamingTemp=嘗試重新命名目標目錄中的檔案時發生錯誤:
ErrorRegisterServer=無法註冊 DLL/OCX: %1
ErrorRegSvr32Failed=RegSvr32 失敗，結束代碼為 %1
ErrorRegisterTypeLib=無法註冊類型程式庫: %1

; *** Uninstall display name markings
UninstallDisplayNameMark=%1 (%2)
UninstallDisplayNameMarks=%1 (%2, %3)
UninstallDisplayNameMark32Bit=32 位元
UninstallDisplayNameMark64Bit=64 位元
UninstallDisplayNameMarkAllUsers=所有使用者
UninstallDisplayNameMarkCurrentUser=目前使用者

; *** Post-installation errors
ErrorOpeningReadme=嘗試開啟讀我檔案時發生錯誤。
ErrorRestartingComputer=安裝程式無法重新啟動電腦。請手動重新啟動。

; *** Uninstaller messages
UninstallNotFound=檔案「%1」不存在，無法解除安裝。
UninstallOpenError=無法開啟檔案「%1」，無法解除安裝。
UninstallUnsupportedVer=此版本的解除安裝程式無法辨識解除安裝記錄檔「%1」的格式，無法解除安裝。
UninstallUnknownEntry=在解除安裝記錄中遇到未知項目 (%1)
ConfirmUninstall=您確定要完全移除 %1 及其所有元件嗎？
UninstallOnlyOnWin64=此安裝只能在 64 位元 Windows 上解除安裝。
OnlyAdminCanUninstall=此安裝只能由具備系統管理員權限的使用者解除安裝。
UninstallStatusLabel=請等待從您的電腦中移除 %1。
UninstalledAll=已成功從您的電腦中移除 %1。
UninstalledMost=%1 解除安裝已完成。%n%n部分項目無法移除，您可以手動將其移除。
UninstalledAndNeedsRestart=若要完成 %1 的解除安裝，必須重新啟動您的電腦。%n%n是否立即重新啟動？
UninstallDataCorrupted=「%1」檔案已損毀，無法解除安裝。

; *** Uninstallation phase messages
ConfirmDeleteSharedFileTitle=刪除共用檔案？
ConfirmDeleteSharedFile2=系統顯示已沒有任何程式使用下列共用檔案。是否希望解除安裝程式刪除此共用檔案？%n%n如果仍有程式使用此檔案卻將其刪除，這些程式可能無法正常運作。如果不確定，請選取「否」。將檔案保留在系統中不會造成任何損害。
SharedFileNameLabel=檔案名稱:
SharedFileLocationLabel=位置:
WizardUninstalling=解除安裝狀態
StatusUninstalling=正在解除安裝 %1...

; *** Shutdown block reasons
ShutdownBlockReasonInstallingApp=正在安裝 %1。
ShutdownBlockReasonUninstallingApp=正在解除安裝 %1。

[CustomMessages]
NameAndVersion=%1 版本 %2
AdditionalIcons=附加捷徑:
CreateDesktopIcon=建立桌面捷徑(&D)
CreateQuickLaunchIcon=建立快速啟動列捷徑(&Q)
ProgramOnTheWeb=%1 網站
UninstallProgram=解除安裝 %1
LaunchProgram=執行 %1
AssocFileExtension=將 %1 與 %2 副檔名關聯(&A)
AssocingFileExtension=正在將 %1 與 %2 副檔名關聯...
AutoStartProgramGroupDescription=啟動:
AutoStartProgram=自動啟動 %1
AddonHostProgramNotFound=無法在您選取的資料夾中找到 %1。%n%n是否仍要繼續？
MsiMigrationRequiresAdmin=偵測到系統層級的 MSI 版 EasyADB 安裝。請重新執行安裝程式並選擇「為所有使用者安裝」（系統管理員權限），以平滑升級並取代舊版本。
MsiMigrationUninstallFailed=解除安裝舊版 MSI 版 EasyADB 失敗（結束碼 %1）。請先結束 EasyADB 或於 Windows「已安裝的應用程式」手動解除安裝後再試。
MsiMigrationPendingReboot=解除安裝舊版 MSI 版 EasyADB 時偵測到安裝目錄仍有檔案被占用並排程於重新開機後刪除。請先重新啟動電腦再執行此安裝程式，以免新版本檔案在重開機後被誤刪。
