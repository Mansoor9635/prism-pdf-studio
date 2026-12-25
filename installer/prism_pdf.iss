; PrismPDF Studio Inno Setup 6 Local Windows Installer Script

#define MyAppName "PrismPDF Studio"
#define MyAppVersion "1.2.0"
#define MyAppPublisher "PrismPDF"
#define MyAppExeName "PrismPDFStudio.exe"

[Setup]
AppId={{7E4C9A82-1D44-4B9E-8F20-91A2B3C4D5E6}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
DefaultDirName={localappdata}\Programs\{#MyAppName}
UsePreviousAppDir=yes
DefaultGroupName={#MyAppName}
AllowNoIcons=yes
PrivilegesRequired=lowest
CloseApplications=yes
RestartApplications=yes
OutputDir=..\dist_installer
OutputBaseFilename=PrismPDFStudio_Setup_{#MyAppVersion}
SetupIconFile=..\assets\icons\prism_pdf.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
VersionInfoVersion={#MyAppVersion}.0
Compression=lzma2/fast
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "pdfopenwith"; Description: "Register 'Open with PrismPDF Studio' for PDF files"; GroupDescription: "File Integration"

[Files]
Source: "..\dist\PrismPDFStudio\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{group}\Uninstall {#MyAppName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Classes\.pdf\OpenWithProgids"; ValueType: string; ValueName: "PrismPDFStudio.PDF"; ValueData: ""; Flags: uninsdeletevalue; Tasks: pdfopenwith
Root: HKCU; Subkey: "Software\Classes\PrismPDFStudio.PDF"; ValueType: string; ValueName: ""; ValueData: "PDF Document (PrismPDF Studio)"; Flags: uninsdeletekey; Tasks: pdfopenwith
Root: HKCU; Subkey: "Software\Classes\PrismPDFStudio.PDF\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: "{app}\{#MyAppExeName},0"; Tasks: pdfopenwith
Root: HKCU; Subkey: "Software\Classes\PrismPDFStudio.PDF\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\{#MyAppExeName}"" ""%1"""; Tasks: pdfopenwith

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "{cm:LaunchProgram,{#StringChange(MyAppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent
