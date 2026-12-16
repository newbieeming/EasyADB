#requires -Version 5.1
<#
.SYNOPSIS
    Embeds Simplified Chinese (2052 / zh-CN) and Traditional Chinese (1028 / zh-TW)
    language transforms (.mst) into a base en-US (1033) Windows Installer (.msi) package.

.DESCRIPTION
    Uses native Windows Installer COM (WindowsInstaller.Installer) with zero external
    dependencies. For each target locale, creates a temporary copy of the base MSI,
    upgrades its database codepage to UTF-8 (65001) via _ForceCodepage, localizes
    ProductLanguage and all present MSI UI/progress/feature/error/custom-action tables,
    generates a transform (.mst) with summary info, embeds the transform into _Storages
    under the decimal LCID ("2052", "1028"), and updates SummaryInformation PID_TEMPLATE
    to advertise all supported languages (e.g. x64;1033,2052,1028).

.PARAMETER MsiPath
    Path to the base en-US MSI file to update in-place.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$MsiPath
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$resolvedMsi = (Resolve-Path -LiteralPath $MsiPath).Path
if (-not (Test-Path -LiteralPath $resolvedMsi -PathType Leaf)) {
    throw "MSI file not found: $MsiPath"
}

# --- Windows Installer COM helpers (PS 5.1 late-bound IDispatch safe) ---
$script:BF_INVOKE = [System.Reflection.BindingFlags]::InvokeMethod
$script:BF_GET    = [System.Reflection.BindingFlags]::GetProperty
$script:BF_SET    = [System.Reflection.BindingFlags]::SetProperty

# MSI OpenDatabase modes
$MSI_OPEN_READONLY = 0
$MSI_OPEN_TRANSACT = 1

# MSI SummaryInfo property IDs
$PID_TEMPLATE = 7

# Suppress codepage-change & missing-row errors when applying transforms across locales
# MSITRANSFORM_ERROR_UPDATENONEXISTINGROW (0x10) | MSITRANSFORM_ERROR_CHANGECODEPAGE (0x20)
$TRANSFORM_ERROR_CONDITIONS = 0x30
$TRANSFORM_VALIDATION = 0

function ConvertTo-ComArgs {
    param([object[]]$Items)
    if ($null -eq $Items -or $Items.Length -eq 0) { return $null }
    $arr = New-Object object[] $Items.Length
    for ($i = 0; $i -lt $Items.Length; $i++) {
        $v = $Items[$i]
        if ($null -ne $v) { $v = $v.PSObject.BaseObject }
        $arr[$i] = $v
    }
    return ,$arr
}

function Invoke-MsiMethod {
    param($Target, [string]$Name, [object[]]$ArgsList = $null)
    $raw = $Target.PSObject.BaseObject
    return $raw.GetType().InvokeMember($Name, $script:BF_INVOKE, $null, $raw, (ConvertTo-ComArgs $ArgsList))
}

function Get-MsiProperty {
    param($Target, [string]$Name, [object[]]$ArgsList = $null)
    $raw = $Target.PSObject.BaseObject
    return $raw.GetType().InvokeMember($Name, $script:BF_GET, $null, $raw, (ConvertTo-ComArgs $ArgsList))
}

function Set-MsiProperty {
    param($Target, [string]$Name, [object[]]$ArgsList)
    $raw = $Target.PSObject.BaseObject
    [void]$raw.GetType().InvokeMember($Name, $script:BF_SET, $null, $raw, (ConvertTo-ComArgs $ArgsList))
}

function Release-ComObject {
    param($Obj)
    if ($null -ne $Obj) {
        try {
            [void][System.Runtime.InteropServices.Marshal]::FinalReleaseComObject($Obj.PSObject.BaseObject)
        } catch {
            # Best-effort cleanup
        }
    }
}

function Test-MsiTableExists {
    param($Db, [string]$TableName)
    # TablePersistent: 0 = temporary, 1 = persistent, 2 = absent/unknown
    $status = Get-MsiProperty $Db 'TablePersistent' @($TableName)
    return ($status -eq 1 -or $status -eq 0)
}

function Set-MsiCodepage {
    param($Db, [string]$WorkDir, [int]$Codepage)
    $idtName = '_ForceCodepage.idt'
    $idtPath = Join-Path $WorkDir $idtName
    [System.IO.File]::WriteAllText($idtPath, "`r`n`r`n$Codepage`t_ForceCodepage`r`n", [System.Text.Encoding]::ASCII)
    [void](Invoke-MsiMethod $Db 'Import' @($WorkDir, $idtName))
}

function Load-WxlStrings {
    param([string]$WxlPath)
    $map = @{}
    if (-not (Test-Path -LiteralPath $WxlPath -PathType Leaf)) {
        return $map
    }
    [xml]$doc = [System.IO.File]::ReadAllText($WxlPath, [System.Text.Encoding]::UTF8)
    foreach ($node in $doc.WixLocalization.String) {
        if ($null -ne $node -and $node.Id) {
            $map[[string]$node.Id] = [string]$node.InnerText
        }
    }
    return $map
}

function Update-SingleKeyTable {
    param(
        $Installer,
        $Db,
        [string]$Table,
        [string]$KeyColumn,
        [string]$ValueColumn,
        [hashtable]$Translations,
        [bool]$KeyIsInteger = $false
    )
    if (-not (Test-MsiTableExists $Db $Table)) { return 0 }

    $updated = 0
    $existingKeys = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::Ordinal)
    $selectView = Invoke-MsiMethod $Db 'OpenView' @("SELECT ``$KeyColumn`` FROM ``$Table``")
    try {
        [void](Invoke-MsiMethod $selectView 'Execute')
        while ($true) {
            $rec = Invoke-MsiMethod $selectView 'Fetch'
            if ($null -eq $rec) { break }
            try {
                $k = if ($KeyIsInteger) {
                    [string](Get-MsiProperty $rec 'IntegerData' @(1))
                } else {
                    [string](Get-MsiProperty $rec 'StringData' @(1))
                }
                [void]$existingKeys.Add($k)
            } finally {
                Release-ComObject $rec
            }
        }
        [void](Invoke-MsiMethod $selectView 'Close')
    } finally {
        Release-ComObject $selectView
    }

    $sql = "UPDATE ``$Table`` SET ``$ValueColumn`` = ? WHERE ``$KeyColumn`` = ?"
    foreach ($entry in $Translations.GetEnumerator()) {
        $keyStr = [string]$entry.Key
        if (-not $existingKeys.Contains($keyStr)) { continue }
        $view = Invoke-MsiMethod $Db 'OpenView' @($sql)
        $rec = Invoke-MsiMethod $Installer 'CreateRecord' @(2)
        try {
            Set-MsiProperty $rec 'StringData' @(1, [string]$entry.Value)
            if ($KeyIsInteger) {
                Set-MsiProperty $rec 'IntegerData' @(2, [int]$entry.Key)
            } else {
                Set-MsiProperty $rec 'StringData' @(2, $keyStr)
            }
            [void](Invoke-MsiMethod $view 'Execute' @($rec))
            [void](Invoke-MsiMethod $view 'Close')
            $updated++
        } finally {
            Release-ComObject $rec
            Release-ComObject $view
        }
    }
    return $updated
}

function Update-ActionTextTable {
    param($Installer, $Db, [hashtable]$Translations)
    if (-not (Test-MsiTableExists $Db 'ActionText')) { return 0 }

    $existing = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::Ordinal)
    $selectView = Invoke-MsiMethod $Db 'OpenView' @('SELECT `Action` FROM `ActionText`')
    try {
        [void](Invoke-MsiMethod $selectView 'Execute')
        while ($true) {
            $rec = Invoke-MsiMethod $selectView 'Fetch'
            if ($null -eq $rec) { break }
            try {
                [void]$existing.Add([string](Get-MsiProperty $rec 'StringData' @(1)))
            } finally {
                Release-ComObject $rec
            }
        }
        [void](Invoke-MsiMethod $selectView 'Close')
    } finally {
        Release-ComObject $selectView
    }

    $updated = 0
    foreach ($entry in $Translations.GetEnumerator()) {
        $action = [string]$entry.Key
        if (-not $existing.Contains($action)) { continue }
        $val = $entry.Value
        $desc = [string]$val.Description
        $hasTemplate = $val.ContainsKey('Template') -and $null -ne $val.Template

        if ($hasTemplate) {
            $sql = 'UPDATE `ActionText` SET `Description` = ?, `Template` = ? WHERE `Action` = ?'
            $view = Invoke-MsiMethod $Db 'OpenView' @($sql)
            $rec = Invoke-MsiMethod $Installer 'CreateRecord' @(3)
            try {
                Set-MsiProperty $rec 'StringData' @(1, $desc)
                Set-MsiProperty $rec 'StringData' @(2, [string]$val.Template)
                Set-MsiProperty $rec 'StringData' @(3, $action)
                [void](Invoke-MsiMethod $view 'Execute' @($rec))
                [void](Invoke-MsiMethod $view 'Close')
                $updated++
            } finally {
                Release-ComObject $rec
                Release-ComObject $view
            }
        } else {
            $sql = 'UPDATE `ActionText` SET `Description` = ? WHERE `Action` = ?'
            $view = Invoke-MsiMethod $Db 'OpenView' @($sql)
            $rec = Invoke-MsiMethod $Installer 'CreateRecord' @(2)
            try {
                Set-MsiProperty $rec 'StringData' @(1, $desc)
                Set-MsiProperty $rec 'StringData' @(2, $action)
                [void](Invoke-MsiMethod $view 'Execute' @($rec))
                [void](Invoke-MsiMethod $view 'Close')
                $updated++
            } finally {
                Release-ComObject $rec
                Release-ComObject $view
            }
        }
    }
    return $updated
}

function Update-DialogTitles {
    param($Installer, $Db, [string]$SetupTitle, [hashtable]$SpecificTitles)
    if (-not (Test-MsiTableExists $Db 'Dialog')) { return 0 }

    $rows = @()
    $selectView = Invoke-MsiMethod $Db 'OpenView' @('SELECT `Dialog`, `Title` FROM `Dialog`')
    try {
        [void](Invoke-MsiMethod $selectView 'Execute')
        while ($true) {
            $rec = Invoke-MsiMethod $selectView 'Fetch'
            if ($null -eq $rec) { break }
            try {
                $rows += [pscustomobject]@{
                    Dialog = [string](Get-MsiProperty $rec 'StringData' @(1))
                    Title  = [string](Get-MsiProperty $rec 'StringData' @(2))
                }
            } finally {
                Release-ComObject $rec
            }
        }
        [void](Invoke-MsiMethod $selectView 'Close')
    } finally {
        Release-ComObject $selectView
    }

    $updated = 0
    $sql = 'UPDATE `Dialog` SET `Title` = ? WHERE `Dialog` = ?'
    foreach ($row in $rows) {
        $newTitle = $null
        if ($SpecificTitles.ContainsKey($row.Dialog)) {
            $newTitle = [string]$SpecificTitles[$row.Dialog]
        } elseif ($row.Title -eq '[ProductName] Setup' -or $row.Title -eq '!(loc.WixUISetup)') {
            $newTitle = $SetupTitle
        }
        if ($null -eq $newTitle -or $newTitle -eq $row.Title) { continue }

        $view = Invoke-MsiMethod $Db 'OpenView' @($sql)
        $rec = Invoke-MsiMethod $Installer 'CreateRecord' @(2)
        try {
            Set-MsiProperty $rec 'StringData' @(1, $newTitle)
            Set-MsiProperty $rec 'StringData' @(2, $row.Dialog)
            [void](Invoke-MsiMethod $view 'Execute' @($rec))
            [void](Invoke-MsiMethod $view 'Close')
            $updated++
        } finally {
            Release-ComObject $rec
            Release-ComObject $view
        }
    }
    return $updated
}

function Update-ControlTexts {
    param(
        $Installer,
        $Db,
        [hashtable]$ExactKeyTranslations,
        [hashtable]$ExactTextTranslations
    )
    if (-not (Test-MsiTableExists $Db 'Control')) { return 0 }

    $rows = @()
    $selectView = Invoke-MsiMethod $Db 'OpenView' @('SELECT `Dialog_`, `Control`, `Text` FROM `Control`')
    try {
        [void](Invoke-MsiMethod $selectView 'Execute')
        while ($true) {
            $rec = Invoke-MsiMethod $selectView 'Fetch'
            if ($null -eq $rec) { break }
            try {
                $rows += [pscustomobject]@{
                    Dialog  = [string](Get-MsiProperty $rec 'StringData' @(1))
                    Control = [string](Get-MsiProperty $rec 'StringData' @(2))
                    Text    = [string](Get-MsiProperty $rec 'StringData' @(3))
                }
            } finally {
                Release-ComObject $rec
            }
        }
        [void](Invoke-MsiMethod $selectView 'Close')
    } finally {
        Release-ComObject $selectView
    }

    $updated = 0
    $sql = 'UPDATE `Control` SET `Text` = ? WHERE `Dialog_` = ? AND `Control` = ?'
    foreach ($row in $rows) {
        $compositeKey = "$($row.Dialog).$($row.Control)"
        $newText = $null
        if ($ExactKeyTranslations.ContainsKey($compositeKey)) {
            $newText = [string]$ExactKeyTranslations[$compositeKey]
        } elseif ($row.Text -and $ExactTextTranslations.ContainsKey($row.Text)) {
            $newText = [string]$ExactTextTranslations[$row.Text]
        }
        if ($null -eq $newText -or $newText -eq $row.Text) { continue }

        $view = Invoke-MsiMethod $Db 'OpenView' @($sql)
        $rec = Invoke-MsiMethod $Installer 'CreateRecord' @(3)
        try {
            Set-MsiProperty $rec 'StringData' @(1, $newText)
            Set-MsiProperty $rec 'StringData' @(2, $row.Dialog)
            Set-MsiProperty $rec 'StringData' @(3, $row.Control)
            [void](Invoke-MsiMethod $view 'Execute' @($rec))
            [void](Invoke-MsiMethod $view 'Close')
            $updated++
        } finally {
            Release-ComObject $rec
            Release-ComObject $view
        }
    }
    return $updated
}

function Get-LocaleCatalog {
    param([string]$ScriptDir)

    $wxlZhCn = Load-WxlStrings (Join-Path $ScriptDir 'MsiInstallerStrings_zh_CN.wxl')
    $wxlZhTw = Load-WxlStrings (Join-Path $ScriptDir 'MsiInstallerStrings_zh_TW.wxl')

    $cnMainFeature = if ($wxlZhCn.ContainsKey('MainFeatureTitle')) { $wxlZhCn['MainFeatureTitle'] } else { '主要功能' }
    $cnDowngrade   = if ($wxlZhCn.ContainsKey('DowngradeErrorMessage')) { $wxlZhCn['DowngradeErrorMessage'] } else { '已安装更高版本的 [ProductName]。降级已禁用，安装程序即将退出。' }
    $cnDisallowUp  = if ($wxlZhCn.ContainsKey('DisallowUpgradeErrorMessage')) { $wxlZhCn['DisallowUpgradeErrorMessage'] } else { '已安装更低版本的 [ProductName]。升级已禁用，安装程序即将退出。' }
    $cnDirExist    = if ($wxlZhCn.ContainsKey('message.install.dir.exist')) { $wxlZhCn['message.install.dir.exist'] } else { '文件夹 [INSTALLDIR] 已存在。是否仍要安装到该文件夹？' }
    $cnSetupTitle  = if ($wxlZhCn.ContainsKey('ShortcutPromptDlg_Title')) { $wxlZhCn['ShortcutPromptDlg_Title'] } else { '[ProductName] 安装程序' }
    $cnScTitle     = if ($wxlZhCn.ContainsKey('ShortcutPromptDlgTitle')) { $wxlZhCn['ShortcutPromptDlgTitle'] } else { '{\WixUI_Font_Title}快捷方式' }
    $cnScDesc      = if ($wxlZhCn.ContainsKey('ShortcutPromptDlgDescription')) { $wxlZhCn['ShortcutPromptDlgDescription'] } else { '选择要创建的快捷方式。' }
    $cnScDesktop   = if ($wxlZhCn.ContainsKey('ShortcutPromptDlgDesktopShortcutControlLabel')) { $wxlZhCn['ShortcutPromptDlgDesktopShortcutControlLabel'] } else { '创建桌面快捷方式' }
    $cnScStart     = if ($wxlZhCn.ContainsKey('ShortcutPromptDlgStartMenuShortcutControlLabel')) { $wxlZhCn['ShortcutPromptDlgStartMenuShortcutControlLabel'] } else { '创建“开始”菜单快捷方式' }

    $twMainFeature = if ($wxlZhTw.ContainsKey('MainFeatureTitle')) { $wxlZhTw['MainFeatureTitle'] } else { '主要功能' }
    $twDowngrade   = if ($wxlZhTw.ContainsKey('DowngradeErrorMessage')) { $wxlZhTw['DowngradeErrorMessage'] } else { '已安裝較高版本的 [ProductName]。已停用降級安裝，安裝程式即將結束。' }
    $twDisallowUp  = if ($wxlZhTw.ContainsKey('DisallowUpgradeErrorMessage')) { $wxlZhTw['DisallowUpgradeErrorMessage'] } else { '已安裝較低版本的 [ProductName]。已停用升級安裝，安裝程式即將結束。' }
    $twDirExist    = if ($wxlZhTw.ContainsKey('message.install.dir.exist')) { $wxlZhTw['message.install.dir.exist'] } else { '資料夾 [INSTALLDIR] 已存在。是否仍要安裝到此資料夾？' }
    $twSetupTitle  = if ($wxlZhTw.ContainsKey('ShortcutPromptDlg_Title')) { $wxlZhTw['ShortcutPromptDlg_Title'] } else { '[ProductName] 安裝程式' }
    $twScTitle     = if ($wxlZhTw.ContainsKey('ShortcutPromptDlgTitle')) { $wxlZhTw['ShortcutPromptDlgTitle'] } else { '{\WixUI_Font_Title}捷徑' }
    $twScDesc      = if ($wxlZhTw.ContainsKey('ShortcutPromptDlgDescription')) { $wxlZhTw['ShortcutPromptDlgDescription'] } else { '選取要建立的捷徑。' }
    $twScDesktop   = if ($wxlZhTw.ContainsKey('ShortcutPromptDlgDesktopShortcutControlLabel')) { $wxlZhTw['ShortcutPromptDlgDesktopShortcutControlLabel'] } else { '建立桌面捷徑' }
    $twScStart     = if ($wxlZhTw.ContainsKey('ShortcutPromptDlgStartMenuShortcutControlLabel')) { $wxlZhTw['ShortcutPromptDlgStartMenuShortcutControlLabel'] } else { '建立「開始」功能表捷徑' }

    return @(
        @{
            Name           = 'zh-CN'
            Lcid           = '2052'
            Codepage       = 65001
            SetupTitle     = $cnSetupTitle
            Feature        = @{ 'DefaultFeature' = $cnMainFeature }
            CustomAction   = @{
                'JpDisallowUpgrade'   = $cnDisallowUp
                'JpDisallowDowngrade' = $cnDowngrade
            }
            DialogTitles   = @{
                'ShortcutPromptDlg'     = $cnSetupTitle
                'InstallDirNotEmptyDlg' = $cnSetupTitle
                'ErrorDlg'              = $cnSetupTitle
                'CancelDlg'             = $cnSetupTitle
            }
            ControlByKey   = @{
                'InstallDirNotEmptyDlg.Text'         = $cnDirExist
                'ShortcutPromptDlg.Title'            = $cnScTitle
                'ShortcutPromptDlg.Description'      = $cnScDesc
                'ShortcutPromptDlg.InstallDesktopShortcut'   = $cnScDesktop
                'ShortcutPromptDlg.InstallStartMenuShortcut' = $cnScStart
            }
            ControlByText  = @{
                '&Next'                                     = '下一步(&N)'
                '&Next >'                                   = '下一步(&N) >'
                '< &Back'                                   = '< 上一步(&B)'
                '&Back'                                     = '上一步(&B)'
                'Cancel'                                    = '取消'
                '&Cancel'                                   = '取消(&C)'
                '&Finish'                                   = '完成(&F)'
                '&Install'                                  = '安装(&I)'
                '&Yes'                                      = '是(&Y)'
                '&No'                                       = '否(&N)'
                '&OK'                                       = '确定(&O)'
                'OK'                                        = '确定'
                '&Retry'                                    = '重试(&R)'
                '&Ignore'                                   = '忽略(&I)'
                '&Remove'                                   = '删除(&R)'
                '&Change'                                   = '更改(&C)'
                '&Repair'                                   = '修复(&R)'
                '&Browse...'                                = '浏览(&B)...'
                'Change...'                                 = '更改...'
                '&Change...'                                = '更改(&C)...'
                'Close'                                     = '关闭'
                '&Close'                                    = '关闭(&C)'
                'Status:'                                   = '状态:'
                '{\WixUI_Font_Bigger}Welcome to the [ProductName] Setup Wizard' = '{\WixUI_Font_Bigger}欢迎使用 [ProductName] 安装向导'
                'The Setup Wizard will install [ProductName] on your computer. Click Next to continue or Cancel to exit the Setup Wizard.' = '安装向导将在您的计算机上安装 [ProductName]。单击“下一步”继续，或单击“取消”退出安装向导。'
                '{\WixUI_Font_Title}Destination Folder'     = '{\WixUI_Font_Title}目标文件夹'
                'Click Next to install to the default folder or click Change to choose another.' = '单击“下一步”安装到默认文件夹，或单击“更改”选择其他文件夹。'
                'Install [ProductName] to:'                 = '将 [ProductName] 安装到:'
                '{\WixUI_Font_Title}Ready to install [ProductName]' = '{\WixUI_Font_Title}准备安装 [ProductName]'
                'Click Install to begin the installation. Click Back to review or change any of your installation settings. Click Cancel to exit the wizard.' = '单击“安装”开始安装。单击“上一步”查看或更改安装设置。单击“取消”退出向导。'
                '{\WixUI_Font_Bigger}Preparing to install...' = '{\WixUI_Font_Bigger}正在准备安装...'
                'Please wait while the Setup Wizard prepares to guide you through the installation.' = '请稍候，安装向导正在准备引导您完成安装。'
                '{\WixUI_Font_Title}Installing [ProductName]' = '{\WixUI_Font_Title}正在安装 [ProductName]'
                'Please wait while the Setup Wizard installs [ProductName].' = '请稍候，安装向导正在安装 [ProductName]。'
                '{\WixUI_Font_Title}Removing [ProductName]' = '{\WixUI_Font_Title}正在删除 [ProductName]'
                'Please wait while the Setup Wizard removes [ProductName].' = '请稍候，安装向导正在删除 [ProductName]。'
                '{\WixUI_Font_Title}Repairing [ProductName]' = '{\WixUI_Font_Title}正在修复 [ProductName]'
                'Please wait while the Setup Wizard repairs [ProductName].' = '请稍候，安装向导正在修复 [ProductName]。'
                '{\WixUI_Font_Bigger}Completed the [ProductName] Setup Wizard' = '{\WixUI_Font_Bigger}已完成 [ProductName] 安装向导'
                'Click the Finish button to exit the Setup Wizard.' = '单击“完成”按钮退出安装向导。'
                '{\WixUI_Font_Bigger}[ProductName] Setup Wizard ended prematurely' = '{\WixUI_Font_Bigger}[ProductName] 安装向导提前结束'
                '[ProductName] Setup Wizard ended prematurely because of an error. Your system has not been modified. To install this program at a later time, run Setup Wizard again. Click the Finish button to exit the Setup Wizard.' = '由于出错，[ProductName] 安装向导提前结束。您的系统未被修改。要稍后安装此程序，请再次运行安装向导。单击“完成”按钮退出安装向导。'
                '[ProductName] setup was interrupted. Your system has not been modified. To install this program at a later time, please run the installation again. Click the Finish button to exit the Setup Wizard.' = '[ProductName] 安装已中断。您的系统未被修改。要稍后安装此程序，请重新运行安装程序。单击“完成”按钮退出安装向导。'
                'Are you sure you want to cancel [ProductName] installation?' = '您确定要取消 [ProductName] 安装吗？'
                'Please wait while the installer finishes determining your disk space requirements.' = '请稍候，安装程序正在计算所需的磁盘空间。'
                'Return'                                    = '返回'
                '&Return'                                   = '返回(&R)'
                '&Exit'                                     = '退出(&E)'
            }
            ActionText     = @{
                'Advertise'                 = @{ Description = '正在通告应用程序' }
                'AllocateRegistrySpace'     = @{ Description = '正在分配注册表空间'; Template = '可用空间: [1]' }
                'AppSearch'                 = @{ Description = '正在搜索已安装的应用程序'; Template = '属性: [1]，签名: [2]' }
                'BindImage'                 = @{ Description = '正在绑定可执行文件'; Template = '文件: [1]' }
                'CCPSearch'                 = @{ Description = '正在搜索符合条件的产品' }
                'CostFinalize'              = @{ Description = '正在计算所需空间' }
                'CostInitialize'            = @{ Description = '正在计算所需空间' }
                'CreateFolders'             = @{ Description = '正在创建文件夹'; Template = '文件夹: [1]' }
                'CreateShortcuts'           = @{ Description = '正在创建快捷方式'; Template = '快捷方式: [1]' }
                'DeleteServices'            = @{ Description = '正在删除服务'; Template = '服务: [1]' }
                'DuplicateFiles'            = @{ Description = '正在创建重复文件'; Template = '文件: [1]，目录: [9]，大小: [6]' }
                'FileCost'                  = @{ Description = '正在计算所需空间' }
                'FindRelatedProducts'       = @{ Description = '正在搜索相关应用程序'; Template = '找到应用程序: [1]' }
                'GenerateScript'            = @{ Description = '正在为操作生成脚本:'; Template = '[1]' }
                'InstallAdminPackage'       = @{ Description = '正在复制网络安装文件'; Template = '文件: [1]，目录: [9]，大小: [6]' }
                'InstallFiles'              = @{ Description = '正在复制新文件'; Template = '文件: [1]，目录: [9]，大小: [6]' }
                'InstallODBC'               = @{ Description = '正在安装 ODBC 组件' }
                'InstallServices'           = @{ Description = '正在安装新服务'; Template = '服务: [2]' }
                'InstallSFPCatalogFile'     = @{ Description = '正在安装系统目录'; Template = '文件: [1]，依赖项: [2]' }
                'InstallValidate'           = @{ Description = '正在验证安装' }
                'LaunchConditions'          = @{ Description = '正在评估启动条件' }
                'MigrateFeatureStates'      = @{ Description = '正在从相关应用程序迁移功能状态'; Template = '应用程序: [1]' }
                'MoveFiles'                 = @{ Description = '正在移动文件'; Template = '文件: [1]，目录: [9]，大小: [6]' }
                'MsiPublishAssemblies'      = @{ Description = '正在发布程序集信息'; Template = '应用程序上下文: [1]，程序集名称: [2]' }
                'MsiUnpublishAssemblies'    = @{ Description = '正在取消发布程序集信息'; Template = '应用程序上下文: [1]，程序集名称: [2]' }
                'PatchFiles'                = @{ Description = '正在修补文件'; Template = '文件: [1]，目录: [2]，大小: [3]' }
                'ProcessComponents'         = @{ Description = '正在更新组件注册' }
                'PublishComponents'         = @{ Description = '正在发布限定组件'; Template = '组件 ID: [1]，限定符: [2]' }
                'PublishFeatures'           = @{ Description = '正在发布产品功能'; Template = '功能: [1]' }
                'PublishProduct'            = @{ Description = '正在发布产品信息' }
                'RegisterClassInfo'         = @{ Description = '正在注册类服务器'; Template = '类 ID: [1]' }
                'RegisterComPlus'           = @{ Description = '正在注册 COM+ 应用程序和组件'; Template = '应用 ID: [1]{{, 应用类型: [2], 用户: [3], RSN: [4]}}' }
                'RegisterExtensionInfo'     = @{ Description = '正在注册扩展服务器'; Template = '扩展名: [1]' }
                'RegisterFonts'             = @{ Description = '正在注册字体'; Template = '字体: [1]' }
                'RegisterMIMEInfo'          = @{ Description = '正在注册 MIME 信息'; Template = 'MIME 内容类型: [1]，扩展名: [2]' }
                'RegisterProduct'           = @{ Description = '正在注册产品'; Template = '[1]' }
                'RegisterProgIdInfo'        = @{ Description = '正在注册程序标识符'; Template = 'ProgId: [1]' }
                'RegisterTypeLibraries'     = @{ Description = '正在注册类型库'; Template = '库 ID: [1]' }
                'RegisterUser'              = @{ Description = '正在注册用户'; Template = '[1]' }
                'RemoveDuplicateFiles'      = @{ Description = '正在删除重复文件'; Template = '文件: [1]，目录: [9]' }
                'RemoveEnvironmentStrings'  = @{ Description = '正在更新环境字符串'; Template = '名称: [1]，值: [2]，操作: [3]' }
                'RemoveExistingProducts'    = @{ Description = '正在删除旧版本应用程序'; Template = '应用程序: [1]，命令行: [2]' }
                'RemoveFiles'               = @{ Description = '正在删除文件'; Template = '文件: [1]，目录: [9]' }
                'RemoveFolders'             = @{ Description = '正在删除文件夹'; Template = '文件夹: [1]' }
                'RemoveIniValues'           = @{ Description = '正在删除 INI 文件条目'; Template = '文件: [1]，节: [2]，键: [3]，值: [4]' }
                'RemoveODBC'                = @{ Description = '正在删除 ODBC 组件' }
                'RemoveRegistryValues'      = @{ Description = '正在删除系统注册表值'; Template = '项: [1]，名称: [2]' }
                'RemoveShortcuts'           = @{ Description = '正在删除快捷方式'; Template = '快捷方式: [1]' }
                'RMCCPSearch'               = @{ Description = '正在搜索符合条件的产品' }
                'Rollback'                  = @{ Description = '正在回滚操作:'; Template = '[1]' }
                'RollbackCleanup'           = @{ Description = '正在删除备份文件'; Template = '文件: [1]' }
                'SelfRegModules'            = @{ Description = '正在注册模块'; Template = '文件: [1]，文件夹: [2]' }
                'SelfUnregModules'          = @{ Description = '正在注销模块'; Template = '文件: [1]，文件夹: [2]' }
                'SetODBCFolders'            = @{ Description = '正在初始化 ODBC 目录' }
                'StartServices'             = @{ Description = '正在启动服务'; Template = '服务: [1]' }
                'StopServices'              = @{ Description = '正在停止服务'; Template = '服务: [1]' }
                'UnmoveFiles'               = @{ Description = '正在删除已移动的文件'; Template = '文件: [1]，目录: [9]' }
                'UnpublishComponents'       = @{ Description = '正在取消发布限定组件'; Template = '组件 ID: [1]，限定符: [2]' }
                'UnpublishFeatures'         = @{ Description = '正在取消发布产品功能'; Template = '功能: [1]' }
                'UnregisterClassInfo'       = @{ Description = '正在注销类服务器'; Template = '类 ID: [1]' }
                'UnregisterComPlus'         = @{ Description = '正在注销 COM+ 应用程序和组件'; Template = '应用 ID: [1]{{, 应用类型: [2]}}' }
                'UnregisterExtensionInfo'   = @{ Description = '正在注销扩展服务器'; Template = '扩展名: [1]' }
                'UnregisterFonts'           = @{ Description = '正在注销字体'; Template = '字体: [1]' }
                'UnregisterMIMEInfo'        = @{ Description = '正在注销 MIME 信息'; Template = 'MIME 内容类型: [1]，扩展名: [2]' }
                'UnregisterProgIdInfo'      = @{ Description = '正在注销程序标识符'; Template = 'ProgId: [1]' }
                'UnregisterTypeLibraries'   = @{ Description = '正在注销类型库'; Template = '库 ID: [1]' }
                'ValidateProductID'         = @{ Description = '正在验证产品 ID' }
                'WixCloseApplications'      = @{ Description = '正在关闭运行中的应用程序' }
                'WriteEnvironmentStrings'   = @{ Description = '正在更新环境字符串'; Template = '名称: [1]，值: [2]，操作: [3]' }
                'WriteIniValues'            = @{ Description = '正在写入 INI 文件值'; Template = '文件: [1]，节: [2]，键: [3]，值: [4]' }
                'WriteRegistryValues'       = @{ Description = '正在写入系统注册表值'; Template = '项: [1]，名称: [2]，值: [3]' }
            }
            UIText         = @{
                'bytes'                = '字节'
                'KB'                   = 'KB'
                'MB'                   = 'MB'
                'GB'                   = 'GB'
                'NewFolder'            = '新建文件夹'
                'TimeRemaining'        = '剩余时间: {[1] 分钟 }{[2] 秒}'
                'VolumeCostAvailable'  = '可用'
                'VolumeCostDifference' = '差额'
                'VolumeCostRequired'   = '需要'
                'VolumeCostSize'       = '磁盘大小'
                'VolumeCostVolume'     = '卷'
                'MenuAbsent'           = '整个功能将不可用'
                'MenuAdvertise'        = '将在首次使用时安装此功能'
                'MenuAllLocal'         = '将整个功能安装在本地硬盘上'
                'MenuLocal'            = '将安装在本地硬盘上'
                'SelCostPending'       = '正在计算此功能的所需空间...'
            }
            Error          = @{
                '0'    = '{{严重错误: }}'
                '1'    = '{{错误 [1]。}}'
                '2'    = '警告 [1]。'
                '4'    = '信息 [1]。'
                '5'    = '安装程序在安装此软件包时遇到意外错误。这可能表示此软件包存在问题。错误代码为 [1]。{{参数为: [2], [3], [4]}}'
                '7'    = '{{磁盘已满: }}'
                '8'    = '操作 [Time]: [1]。[2]'
                '9'    = '[ProductName]'
                '10'   = '{[2]}{, [3]}{, [4]}'
                '11'   = '消息类型: [1]，参数: [2]'
                '12'   = '=== 日志记录已开始: [Date]  [Time] ==='
                '13'   = '=== 日志记录已停止: [Date]  [Time] ==='
                '14'   = '操作开始 [Time]: [1]。'
                '15'   = '操作结束 [Time]: [1]。返回值 [2]。'
                '16'   = '剩余时间: {[1] 分钟 }{[2] 秒}'
                '17'   = '内存不足。请先关闭其他应用程序，然后重试。'
                '18'   = '安装程序已停止响应。'
                '19'   = '安装程序提前停止。'
                '20'   = '请稍候，Windows 正在配置 [ProductName]'
                '21'   = '正在收集所需信息...'
                '22'   = '正在删除此应用程序的旧版本...'
                '23'   = '正在准备删除此应用程序的旧版本...'
                '32'   = '安装程序成功完成安装。'
                '33'   = '安装程序未能完成安装。'
                '1101' = '读取文件 [2] 时出错。{{系统错误 [3]。}}请确认该文件存在并且您可以访问它。'
                '1303' = '安装程序没有足够权限访问此目录: [2]。安装无法继续。请以管理员身份登录或联系系统管理员。'
                '1304' = '写入文件 [2] 时出错。请确认您可以访问该目录。'
                '1309' = '读取文件 [3] 时出错。{{系统错误 [2]。}}请确认该文件存在并且您可以访问它。'
                '1310' = '写入文件 [3] 时出错。{{系统错误 [2]。}}请确认您可以访问该目录。'
                '1321' = '安装程序没有足够权限修改此文件: [2]。'
                '1500' = '另一个安装正在进行中。必须先完成该安装，然后才能继续此安装。'
                '1602' = '您确定要取消吗？'
                '1603' = '文件 [2][3] 正在被以下进程使用: 名称: [4]，ID: [5]，窗口标题: “[6]”。请关闭该应用程序并重试。'
                '1704' = '[2] 的安装当前已挂起。必须先撤销该安装所做的更改才能继续。是否要撤销这些更改？'
                '1705' = '此产品的先前安装正在进行中。必须先撤销该安装所做的更改才能继续。是否要撤销这些更改？'
                '1707' = '安装已成功完成。'
                '1708' = '安装失败。'
                '1709' = '产品: [2] -- [3]'
                '1714' = '无法删除 [ProductName] 的旧版本。请联系您的技术支持团队。{{系统错误 [2]。}}'
                '1719' = '无法访问 Windows Installer 服务。如果未正确安装 Windows Installer，则可能发生这种情况。'
                '1925' = '您没有足够权限为计算机上的所有用户完成此安装。请以管理员身份登录，然后重试此安装。'
            }
        },
        @{
            Name           = 'zh-TW'
            Lcid           = '1028'
            Codepage       = 65001
            SetupTitle     = $twSetupTitle
            Feature        = @{ 'DefaultFeature' = $twMainFeature }
            CustomAction   = @{
                'JpDisallowUpgrade'   = $twDisallowUp
                'JpDisallowDowngrade' = $twDowngrade
            }
            DialogTitles   = @{
                'ShortcutPromptDlg'     = $twSetupTitle
                'InstallDirNotEmptyDlg' = $twSetupTitle
                'ErrorDlg'              = $twSetupTitle
                'CancelDlg'             = $twSetupTitle
            }
            ControlByKey   = @{
                'InstallDirNotEmptyDlg.Text'         = $twDirExist
                'ShortcutPromptDlg.Title'            = $twScTitle
                'ShortcutPromptDlg.Description'      = $twScDesc
                'ShortcutPromptDlg.InstallDesktopShortcut'   = $twScDesktop
                'ShortcutPromptDlg.InstallStartMenuShortcut' = $twScStart
            }
            ControlByText  = @{
                '&Next'                                     = '下一步(&N)'
                '&Next >'                                   = '下一步(&N) >'
                '< &Back'                                   = '< 上一步(&B)'
                '&Back'                                     = '上一步(&B)'
                'Cancel'                                    = '取消'
                '&Cancel'                                   = '取消(&C)'
                '&Finish'                                   = '完成(&F)'
                '&Install'                                  = '安裝(&I)'
                '&Yes'                                      = '是(&Y)'
                '&No'                                       = '否(&N)'
                '&OK'                                       = '確定(&O)'
                'OK'                                        = '確定'
                '&Retry'                                    = '重試(&R)'
                '&Ignore'                                   = '略過(&I)'
                '&Remove'                                   = '移除(&R)'
                '&Change'                                   = '變更(&C)'
                '&Repair'                                   = '修復(&R)'
                '&Browse...'                                = '瀏覽(&B)...'
                'Change...'                                 = '變更...'
                '&Change...'                                = '變更(&C)...'
                'Close'                                     = '關閉'
                '&Close'                                    = '關閉(&C)'
                'Status:'                                   = '狀態:'
                '{\WixUI_Font_Bigger}Welcome to the [ProductName] Setup Wizard' = '{\WixUI_Font_Bigger}歡迎使用 [ProductName] 安裝精靈'
                'The Setup Wizard will install [ProductName] on your computer. Click Next to continue or Cancel to exit the Setup Wizard.' = '安裝精靈會在您的電腦上安裝 [ProductName]。按一下「下一步」繼續，或按一下「取消」結束安裝精靈。'
                '{\WixUI_Font_Title}Destination Folder'     = '{\WixUI_Font_Title}目標資料夾'
                'Click Next to install to the default folder or click Change to choose another.' = '按一下「下一步」安裝至預設資料夾，或按一下「變更」選擇其他資料夾。'
                'Install [ProductName] to:'                 = '將 [ProductName] 安裝至:'
                '{\WixUI_Font_Title}Ready to install [ProductName]' = '{\WixUI_Font_Title}準備安裝 [ProductName]'
                'Click Install to begin the installation. Click Back to review or change any of your installation settings. Click Cancel to exit the wizard.' = '按一下「安裝」開始安裝。按一下「上一步」檢視或變更安裝設定。按一下「取消」結束精靈。'
                '{\WixUI_Font_Bigger}Preparing to install...' = '{\WixUI_Font_Bigger}正在準備安裝...'
                'Please wait while the Setup Wizard prepares to guide you through the installation.' = '請稍候，安裝精靈正在準備引導您完成安裝。'
                '{\WixUI_Font_Title}Installing [ProductName]' = '{\WixUI_Font_Title}正在安裝 [ProductName]'
                'Please wait while the Setup Wizard installs [ProductName].' = '請稍候，安裝精靈正在安裝 [ProductName]。'
                '{\WixUI_Font_Title}Removing [ProductName]' = '{\WixUI_Font_Title}正在移除 [ProductName]'
                'Please wait while the Setup Wizard removes [ProductName].' = '請稍候，安裝精靈正在移除 [ProductName]。'
                '{\WixUI_Font_Title}Repairing [ProductName]' = '{\WixUI_Font_Title}正在修復 [ProductName]'
                'Please wait while the Setup Wizard repairs [ProductName].' = '請稍候，安裝精靈正在修復 [ProductName]。'
                '{\WixUI_Font_Bigger}Completed the [ProductName] Setup Wizard' = '{\WixUI_Font_Bigger}已完成 [ProductName] 安裝精靈'
                'Click the Finish button to exit the Setup Wizard.' = '按一下「完成」按鈕結束安裝精靈。'
                '{\WixUI_Font_Bigger}[ProductName] Setup Wizard ended prematurely' = '{\WixUI_Font_Bigger}[ProductName] 安裝精靈提前結束'
                '[ProductName] Setup Wizard ended prematurely because of an error. Your system has not been modified. To install this program at a later time, run Setup Wizard again. Click the Finish button to exit the Setup Wizard.' = '因為發生錯誤，[ProductName] 安裝精靈提前結束。您的系統尚未修改。若要稍後安裝此程式，請再次執行安裝精靈。按一下「完成」按鈕結束安裝精靈。'
                '[ProductName] setup was interrupted. Your system has not been modified. To install this program at a later time, please run the installation again. Click the Finish button to exit the Setup Wizard.' = '[ProductName] 安裝已中斷。您的系統尚未修改。若要稍後安裝此程式，請重新執行安裝程式。按一下「完成」按鈕結束安裝精靈。'
                'Are you sure you want to cancel [ProductName] installation?' = '您確定要取消 [ProductName] 安裝嗎？'
                'Please wait while the installer finishes determining your disk space requirements.' = '請稍候，安裝程式正在計算所需的磁碟空間。'
                'Return'                                    = '返回'
                '&Return'                                   = '返回(&R)'
                '&Exit'                                     = '結束(&E)'
            }
            ActionText     = @{
                'Advertise'                 = @{ Description = '正在通告應用程式' }
                'AllocateRegistrySpace'     = @{ Description = '正在配置登錄空間'; Template = '可用空間: [1]' }
                'AppSearch'                 = @{ Description = '正在搜尋已安裝的應用程式'; Template = '屬性: [1]，簽章: [2]' }
                'BindImage'                 = @{ Description = '正在繫結可執行檔'; Template = '檔案: [1]' }
                'CCPSearch'                 = @{ Description = '正在搜尋符合條件的產品' }
                'CostFinalize'              = @{ Description = '正在計算所需空間' }
                'CostInitialize'            = @{ Description = '正在計算所需空間' }
                'CreateFolders'             = @{ Description = '正在建立資料夾'; Template = '資料夾: [1]' }
                'CreateShortcuts'           = @{ Description = '正在建立捷徑'; Template = '捷徑: [1]' }
                'DeleteServices'            = @{ Description = '正在刪除服務'; Template = '服務: [1]' }
                'DuplicateFiles'            = @{ Description = '正在建立重複檔案'; Template = '檔案: [1]，目錄: [9]，大小: [6]' }
                'FileCost'                  = @{ Description = '正在計算所需空間' }
                'FindRelatedProducts'       = @{ Description = '正在搜尋相關應用程式'; Template = '找到應用程式: [1]' }
                'GenerateScript'            = @{ Description = '正在為動作產生指令碼:'; Template = '[1]' }
                'InstallAdminPackage'       = @{ Description = '正在複製網路安裝檔案'; Template = '檔案: [1]，目錄: [9]，大小: [6]' }
                'InstallFiles'              = @{ Description = '正在複製新檔案'; Template = '檔案: [1]，目錄: [9]，大小: [6]' }
                'InstallODBC'               = @{ Description = '正在安裝 ODBC 元件' }
                'InstallServices'           = @{ Description = '正在安裝新服務'; Template = '服務: [2]' }
                'InstallSFPCatalogFile'     = @{ Description = '正在安裝系統目錄'; Template = '檔案: [1]，相依性: [2]' }
                'InstallValidate'           = @{ Description = '正在驗證安裝' }
                'LaunchConditions'          = @{ Description = '正在評估啟動條件' }
                'MigrateFeatureStates'      = @{ Description = '正在從相關應用程式移轉功能狀態'; Template = '應用程式: [1]' }
                'MoveFiles'                 = @{ Description = '正在移動檔案'; Template = '檔案: [1]，目錄: [9]，大小: [6]' }
                'MsiPublishAssemblies'      = @{ Description = '正在發行組件資訊'; Template = '應用程式內容: [1]，組件名稱: [2]' }
                'MsiUnpublishAssemblies'    = @{ Description = '正在取消發行組件資訊'; Template = '應用程式內容: [1]，組件名稱: [2]' }
                'PatchFiles'                = @{ Description = '正在修補檔案'; Template = '檔案: [1]，目錄: [2]，大小: [3]' }
                'ProcessComponents'         = @{ Description = '正在更新元件註冊' }
                'PublishComponents'         = @{ Description = '正在發行限定元件'; Template = '元件 ID: [1]，限定詞: [2]' }
                'PublishFeatures'           = @{ Description = '正在發行產品功能'; Template = '功能: [1]' }
                'PublishProduct'            = @{ Description = '正在發行產品資訊' }
                'RegisterClassInfo'         = @{ Description = '正在註冊類別伺服器'; Template = '類別 ID: [1]' }
                'RegisterComPlus'           = @{ Description = '正在註冊 COM+ 應用程式與元件'; Template = '應用程式 ID: [1]{{, 應用程式類型: [2], 使用者: [3], RSN: [4]}}' }
                'RegisterExtensionInfo'     = @{ Description = '正在註冊副檔名伺服器'; Template = '副檔名: [1]' }
                'RegisterFonts'             = @{ Description = '正在註冊字型'; Template = '字型: [1]' }
                'RegisterMIMEInfo'          = @{ Description = '正在註冊 MIME 資訊'; Template = 'MIME 內容類型: [1]，副檔名: [2]' }
                'RegisterProduct'           = @{ Description = '正在註冊產品'; Template = '[1]' }
                'RegisterProgIdInfo'        = @{ Description = '正在註冊程式識別碼'; Template = 'ProgId: [1]' }
                'RegisterTypeLibraries'     = @{ Description = '正在註冊類型程式庫'; Template = '程式庫 ID: [1]' }
                'RegisterUser'              = @{ Description = '正在註冊使用者'; Template = '[1]' }
                'RemoveDuplicateFiles'      = @{ Description = '正在移除重複檔案'; Template = '檔案: [1]，目錄: [9]' }
                'RemoveEnvironmentStrings'  = @{ Description = '正在更新環境字串'; Template = '名稱: [1]，值: [2]，動作: [3]' }
                'RemoveExistingProducts'    = @{ Description = '正在移除舊版應用程式'; Template = '應用程式: [1]，命令列: [2]' }
                'RemoveFiles'               = @{ Description = '正在移除檔案'; Template = '檔案: [1]，目錄: [9]' }
                'RemoveFolders'             = @{ Description = '正在移除資料夾'; Template = '資料夾: [1]' }
                'RemoveIniValues'           = @{ Description = '正在移除 INI 檔案項目'; Template = '檔案: [1]，區段: [2]，機碼: [3]，值: [4]' }
                'RemoveODBC'                = @{ Description = '正在移除 ODBC 元件' }
                'RemoveRegistryValues'      = @{ Description = '正在移除系統登錄值'; Template = '機碼: [1]，名稱: [2]' }
                'RemoveShortcuts'           = @{ Description = '正在移除捷徑'; Template = '捷徑: [1]' }
                'RMCCPSearch'               = @{ Description = '正在搜尋符合條件的產品' }
                'Rollback'                  = @{ Description = '正在復原動作:'; Template = '[1]' }
                'RollbackCleanup'           = @{ Description = '正在移除備份檔案'; Template = '檔案: [1]' }
                'SelfRegModules'            = @{ Description = '正在註冊模組'; Template = '檔案: [1]，資料夾: [2]' }
                'SelfUnregModules'          = @{ Description = '正在取消註冊模組'; Template = '檔案: [1]，資料夾: [2]' }
                'SetODBCFolders'            = @{ Description = '正在初始化 ODBC 目錄' }
                'StartServices'             = @{ Description = '正在啟動服務'; Template = '服務: [1]' }
                'StopServices'              = @{ Description = '正在停止服務'; Template = '服務: [1]' }
                'UnmoveFiles'               = @{ Description = '正在移除已移動的檔案'; Template = '檔案: [1]，目錄: [9]' }
                'UnpublishComponents'       = @{ Description = '正在取消發行限定元件'; Template = '元件 ID: [1]，限定詞: [2]' }
                'UnpublishFeatures'         = @{ Description = '正在取消發行產品功能'; Template = '功能: [1]' }
                'UnregisterClassInfo'       = @{ Description = '正在取消註冊類別伺服器'; Template = '類別 ID: [1]' }
                'UnregisterComPlus'         = @{ Description = '正在取消註冊 COM+ 應用程式與元件'; Template = '應用程式 ID: [1]{{, 應用程式類型: [2]}}' }
                'UnregisterExtensionInfo'   = @{ Description = '正在取消註冊副檔名伺服器'; Template = '副檔名: [1]' }
                'UnregisterFonts'           = @{ Description = '正在取消註冊字型'; Template = '字型: [1]' }
                'UnregisterMIMEInfo'        = @{ Description = '正在取消註冊 MIME 資訊'; Template = 'MIME 內容類型: [1]，副檔名: [2]' }
                'UnregisterProgIdInfo'      = @{ Description = '正在取消註冊程式識別碼'; Template = 'ProgId: [1]' }
                'UnregisterTypeLibraries'   = @{ Description = '正在取消註冊類型程式庫'; Template = '程式庫 ID: [1]' }
                'ValidateProductID'         = @{ Description = '正在驗證產品 ID' }
                'WixCloseApplications'      = @{ Description = '正在關閉執行中的應用程式' }
                'WriteEnvironmentStrings'   = @{ Description = '正在更新環境字串'; Template = '名稱: [1]，值: [2]，動作: [3]' }
                'WriteIniValues'            = @{ Description = '正在寫入 INI 檔案值'; Template = '檔案: [1]，區段: [2]，機碼: [3]，值: [4]' }
                'WriteRegistryValues'       = @{ Description = '正在寫入系統登錄值'; Template = '機碼: [1]，名稱: [2]，值: [3]' }
            }
            UIText         = @{
                'bytes'                = '位元組'
                'KB'                   = 'KB'
                'MB'                   = 'MB'
                'GB'                   = 'GB'
                'NewFolder'            = '新增資料夾'
                'TimeRemaining'        = '剩餘時間: {[1] 分鐘 }{[2] 秒}'
                'VolumeCostAvailable'  = '可用'
                'VolumeCostDifference' = '差異'
                'VolumeCostRequired'   = '需要'
                'VolumeCostSize'       = '磁碟大小'
                'VolumeCostVolume'     = '磁碟區'
                'MenuAbsent'           = '整個功能將無法使用'
                'MenuAdvertise'        = '將在首次使用時安裝此功能'
                'MenuAllLocal'         = '將整個功能安裝在本機硬碟上'
                'MenuLocal'            = '將安裝在本機硬碟上'
                'SelCostPending'       = '正在計算此功能所需的空間...'
            }
            Error          = @{
                '0'    = '{{嚴重錯誤: }}'
                '1'    = '{{錯誤 [1]。}}'
                '2'    = '警告 [1]。'
                '4'    = '資訊 [1]。'
                '5'    = '安裝程式在安裝此封裝時遇到未預期的錯誤。這可能表示此封裝有問題。錯誤代碼為 [1]。{{引數為: [2], [3], [4]}}'
                '7'    = '{{磁碟已滿: }}'
                '8'    = '動作 [Time]: [1]。[2]'
                '9'    = '[ProductName]'
                '10'   = '{[2]}{, [3]}{, [4]}'
                '11'   = '訊息類型: [1]，引數: [2]'
                '12'   = '=== 記錄已開始: [Date]  [Time] ==='
                '13'   = '=== 記錄已停止: [Date]  [Time] ==='
                '14'   = '動作開始 [Time]: [1]。'
                '15'   = '動作結束 [Time]: [1]。傳回值 [2]。'
                '16'   = '剩餘時間: {[1] 分鐘 }{[2] 秒}'
                '17'   = '記憶體不足。請先關閉其他應用程式，然後再試一次。'
                '18'   = '安裝程式已停止回應。'
                '19'   = '安裝程式提前停止。'
                '20'   = '請稍候，Windows 正在設定 [ProductName]'
                '21'   = '正在收集必要資訊...'
                '22'   = '正在移除此應用程式的舊版本...'
                '23'   = '正在準備移除此應用程式的舊版本...'
                '32'   = '安裝程式已順利完成安裝。'
                '33'   = '安裝程式無法完成安裝。'
                '1101' = '讀取檔案 [2] 時發生錯誤。{{系統錯誤 [3]。}}請確認該檔案存在且您具有存取權限。'
                '1303' = '安裝程式沒有足夠的權限存取此目錄: [2]。安裝無法繼續。請以系統管理員身分登入或連絡系統管理員。'
                '1304' = '寫入檔案 [2] 時發生錯誤。請確認您具有存取該目錄的權限。'
                '1309' = '讀取檔案 [3] 時發生錯誤。{{系統錯誤 [2]。}}請確認該檔案存在且您具有存取權限。'
                '1310' = '寫入檔案 [3] 時發生錯誤。{{系統錯誤 [2]。}}請確認您具有存取該目錄的權限。'
                '1321' = '安裝程式沒有足夠的權限修改此檔案: [2]。'
                '1500' = '另一個安裝正在進行中。您必須先完成該安裝，才能繼續此安裝。'
                '1602' = '您確定要取消嗎？'
                '1603' = '檔案 [2][3] 正由下列處理序使用: 名稱: [4]，ID: [5]，視窗標題:「[6]」。請關閉該應用程式並重試。'
                '1704' = '[2] 的安裝目前已暫停。您必須先復原該安裝所做的變更才能繼續。是否要復原這些變更？'
                '1705' = '此產品先前的安裝正在進行中。您必須先復原該安裝所做的變更才能繼續。是否要復原這些變更？'
                '1707' = '安裝已順利完成。'
                '1708' = '安裝失敗。'
                '1709' = '產品: [2] -- [3]'
                '1714' = '無法移除 [ProductName] 的舊版本。請連絡您的技術支援人員。{{系統錯誤 [2]。}}'
                '1719' = '無法存取 Windows Installer 服務。如果未正確安裝 Windows Installer，可能會發生此狀況。'
                '1925' = '您沒有足夠的權限為這部電腦的所有使用者完成此安裝。請以系統管理員身分登入，然後再試一次。'
            }
        }
    )
}

function Embed-TransformIntoStorage {
    param($Installer, $Db, [string]$StorageName, [string]$MstPath)

    # Remove existing embedded transform of same LCID for idempotency
    $delView = Invoke-MsiMethod $Db 'OpenView' @('DELETE FROM `_Storages` WHERE `Name` = ?')
    $delRec = Invoke-MsiMethod $Installer 'CreateRecord' @(1)
    try {
        Set-MsiProperty $delRec 'StringData' @(1, $StorageName)
        [void](Invoke-MsiMethod $delView 'Execute' @($delRec))
        [void](Invoke-MsiMethod $delView 'Close')
    } finally {
        Release-ComObject $delRec
        Release-ComObject $delView
    }

    $insView = Invoke-MsiMethod $Db 'OpenView' @('INSERT INTO `_Storages` (`Name`, `Data`) VALUES (?, ?)')
    $insRec = Invoke-MsiMethod $Installer 'CreateRecord' @(2)
    try {
        Set-MsiProperty $insRec 'StringData' @(1, $StorageName)
        [void](Invoke-MsiMethod $insRec 'SetStream' @(2, $MstPath))
        [void](Invoke-MsiMethod $insView 'Execute' @($insRec))
        [void](Invoke-MsiMethod $insView 'Close')
    } finally {
        Release-ComObject $insRec
        Release-ComObject $insView
    }
}

$workDir = Join-Path ([System.IO.Path]::GetTempPath()) ('easyadb-msi-l10n-' + [System.Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $workDir -Force | Out-Null

$installer = New-Object -ComObject WindowsInstaller.Installer
try {
    $catalog = Get-LocaleCatalog -ScriptDir $PSScriptRoot
    $generatedTransforms = @()

    # Read platform prefix (e.g. "x64") and base language from base MSI PID_TEMPLATE
    $baseInspectDb = Invoke-MsiMethod $installer 'OpenDatabase' @($resolvedMsi, $MSI_OPEN_READONLY)
    $baseSi = Get-MsiProperty $baseInspectDb 'SummaryInformation' @(0)
    try {
        $baseTemplate = [string](Get-MsiProperty $baseSi 'Property' @($PID_TEMPLATE))
    } finally {
        Release-ComObject $baseSi
        Release-ComObject $baseInspectDb
    }
    [System.GC]::Collect()
    [System.GC]::WaitForPendingFinalizers()

    $platformPrefix = 'x64'
    $baseLang = '1033'
    if ($baseTemplate -match '^([^;]*);([0-9]+)') {
        if (-not [string]::IsNullOrWhiteSpace($Matches[1])) { $platformPrefix = $Matches[1] }
        $baseLang = $Matches[2]
    }

    foreach ($locale in $catalog) {
        $lcid = [string]$locale.Lcid
        $locName = [string]$locale.Name
        $locMsi = Join-Path $workDir "localized_$lcid.msi"
        $mstPath = Join-Path $workDir "$lcid.mst"

        Copy-Item -LiteralPath $resolvedMsi -Destination $locMsi -Force

        $dbLoc = Invoke-MsiMethod $installer 'OpenDatabase' @($locMsi, $MSI_OPEN_TRANSACT)
        try {
            # Upgrade localized copy's database codepage to UTF-8 (65001) so all Chinese characters encode losslessly
            Set-MsiCodepage -Db $dbLoc -WorkDir $workDir -Codepage ([int]$locale.Codepage)

            # Update ProductLanguage property
            $cProp = Update-SingleKeyTable -Installer $installer -Db $dbLoc -Table 'Property' -KeyColumn 'Property' -ValueColumn 'Value' -Translations @{ 'ProductLanguage' = $lcid }
            $cFeat = Update-SingleKeyTable -Installer $installer -Db $dbLoc -Table 'Feature' -KeyColumn 'Feature' -ValueColumn 'Title' -Translations $locale.Feature
            $cCa   = Update-SingleKeyTable -Installer $installer -Db $dbLoc -Table 'CustomAction' -KeyColumn 'Action' -ValueColumn 'Target' -Translations $locale.CustomAction
            $cAct  = Update-ActionTextTable -Installer $installer -Db $dbLoc -Translations $locale.ActionText
            $cUi   = Update-SingleKeyTable -Installer $installer -Db $dbLoc -Table 'UIText' -KeyColumn 'Key' -ValueColumn 'Text' -Translations $locale.UIText
            $cDlg  = Update-DialogTitles -Installer $installer -Db $dbLoc -SetupTitle $locale.SetupTitle -SpecificTitles $locale.DialogTitles
            $cCtrl = Update-ControlTexts -Installer $installer -Db $dbLoc -ExactKeyTranslations $locale.ControlByKey -ExactTextTranslations $locale.ControlByText
            $cErr  = Update-SingleKeyTable -Installer $installer -Db $dbLoc -Table 'Error' -KeyColumn 'Error' -ValueColumn 'Message' -Translations $locale.Error -KeyIsInteger $true

            $siLoc = Get-MsiProperty $dbLoc 'SummaryInformation' @(10)
            try {
                Set-MsiProperty $siLoc 'Property' @($PID_TEMPLATE, "$platformPrefix;$lcid")
                [void](Invoke-MsiMethod $siLoc 'Persist')
            } finally {
                Release-ComObject $siLoc
            }

            [void](Invoke-MsiMethod $dbLoc 'Commit')
        } finally {
            Release-ComObject $dbLoc
        }

        [System.GC]::Collect()
        [System.GC]::WaitForPendingFinalizers()

        # Reopen both databases read-only to generate transform and summary info cleanly
        $dbLocRo = Invoke-MsiMethod $installer 'OpenDatabase' @($locMsi, $MSI_OPEN_READONLY)
        $dbBaseRo = Invoke-MsiMethod $installer 'OpenDatabase' @($resolvedMsi, $MSI_OPEN_READONLY)
        try {
            $hasDiff = Invoke-MsiMethod $dbLocRo 'GenerateTransform' @($dbBaseRo, $mstPath)
            if (-not $hasDiff) {
                throw "GenerateTransform reported no differences for locale $locName ($lcid)."
            }
            [void](Invoke-MsiMethod $dbLocRo 'CreateTransformSummaryInfo' @($dbBaseRo, $mstPath, $TRANSFORM_ERROR_CONDITIONS, $TRANSFORM_VALIDATION))
        } finally {
            Release-ComObject $dbLocRo
            Release-ComObject $dbBaseRo
        }

        [System.GC]::Collect()
        [System.GC]::WaitForPendingFinalizers()

        $generatedTransforms += [pscustomobject]@{
            Name    = $locName
            Lcid    = $lcid
            MstPath = $mstPath
            Summary = "Property=$cProp, Feature=$cFeat, CustomAction=$cCa, ActionText=$cAct, UIText=$cUi, Dialog=$cDlg, Control=$cCtrl, Error=$cErr"
        }
    }

    # Embed all generated transforms into _Storages and update SummaryInfo PID_TEMPLATE
    $dbTarget = Invoke-MsiMethod $installer 'OpenDatabase' @($resolvedMsi, $MSI_OPEN_TRANSACT)
    try {
        $langList = New-Object 'System.Collections.Generic.List[string]'
        $langList.Add($baseLang)

        foreach ($t in $generatedTransforms) {
            Embed-TransformIntoStorage -Installer $installer -Db $dbTarget -StorageName $t.Lcid -MstPath $t.MstPath
            if (-not $langList.Contains($t.Lcid)) {
                $langList.Add($t.Lcid)
            }
            Write-Host "[embed-msi-transforms] Embedded $($t.Name) (:$($t.Lcid)) -> $($t.Summary)"
        }

        $newTemplate = "$platformPrefix;$($langList -join ',')"
        $siTarget = Get-MsiProperty $dbTarget 'SummaryInformation' @(10)
        try {
            Set-MsiProperty $siTarget 'Property' @($PID_TEMPLATE, $newTemplate)
            [void](Invoke-MsiMethod $siTarget 'Persist')
        } finally {
            Release-ComObject $siTarget
        }

        [void](Invoke-MsiMethod $dbTarget 'Commit')
        Write-Host "[embed-msi-transforms] Updated MSI PID_TEMPLATE to '$newTemplate' on $resolvedMsi"
    } finally {
        Release-ComObject $dbTarget
    }
} finally {
    Release-ComObject $installer
    [System.GC]::Collect()
    [System.GC]::WaitForPendingFinalizers()
    if (Test-Path -LiteralPath $workDir) {
        Remove-Item -LiteralPath $workDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
