using System;
using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Reactive;
using System.Threading.Tasks;
using Avalonia.Threading;
using MsBox.Avalonia;
using ReactiveUI;
using SecVaultUpdater.Models;

namespace SecVaultUpdater.ViewModels;

public class MainWindowViewModel : ViewModelBase
{
    private UpdateState _updateState;
    private int         _progressValue;
    private bool        _isInstalling;
    private string?     _statusText;
    private string?     _versionText;
    private readonly string _currentVersion = UpdaterModel.GetCurrentVersion();

    /// <summary>The installed version, then "installed → new" once an update is found.</summary>
    public string? VersionText
    {
        get => _versionText;
        private set => this.RaiseAndSetIfChanged(ref _versionText, value);
    }

    public string? StatusText
    {
        get => _statusText;
        private set => this.RaiseAndSetIfChanged(ref _statusText, value);
    }
    
    public UpdateState UpdateState
    {
        get => _updateState;
        set
        {
            this.RaiseAndSetIfChanged(ref _updateState, value);
            StatusText = value.GetDisplayText();
        }
    }

    public int ProgressValue
    {
        get => _progressValue;
        set => this.RaiseAndSetIfChanged(ref _progressValue, value);
    }

    public bool IsInstalling
    {
        get => _isInstalling;
        set => this.RaiseAndSetIfChanged(ref _isInstalling, value);
    }

    public ReactiveCommand<Unit, Unit> CheckForUpdatesCommand { get; }

    public ReactiveCommand<Unit, Unit> LaunchMainAppCommand { get; }

    public MainWindowViewModel()
    {
        CheckForUpdatesCommand = ReactiveCommand.CreateFromTask(CheckForUpdates);
        LaunchMainAppCommand   = ReactiveCommand.Create(LaunchMainApp);
        VersionText            = $"Installed version: {Display(_currentVersion)}";

        // Run through the command on the UI thread: the button is disabled while it runs, bindings are updated on
        // the UI thread, and the error dialog can open (it can't be shown from a background thread, which used to
        // leave the window stuck on "Downloading..." whenever installing failed).
        Dispatcher.UIThread.Post(() => CheckForUpdatesCommand.Execute().Subscribe(_ => { }, _ => { }));
    }

    private async Task CheckForUpdates()
    {
        try
        {
            UpdateState = UpdateState.CheckingUpdates;
            VersionInfo updateInfo;
            try
            {
                updateInfo = await UpdaterModel.GetUpdateInfo(UpdaterModel.UpdateJsonUrl);
            }
            catch (Exception ex) when (ex is HttpRequestException or TaskCanceledException)
            {
                // Offline, or GitHub didn't answer in time: open SecVault anyway and check again next time.
                WriteLog(ex);
                LaunchMainApp();
                return;
            }

            if (Version.Parse(updateInfo.Version) > Version.Parse(_currentVersion))
            {
                // Refuse before downloading anything if update.json isn't signed with the release key.
                UpdaterModel.VerifySignature(updateInfo);
                UpdateState = UpdateState.UpdateFound;
                StatusText  = $"Downloading SecVault {updateInfo.Version}...";
                VersionText = $"Updating from {Display(_currentVersion)} to {updateInfo.Version}";
                await DownloadUpdate(updateInfo);
            }
            else
            {
                UpdateState = UpdateState.UpToDate;
                VersionText = $"SecVault {Display(_currentVersion)} is the latest version";
                LaunchMainApp();
            }
        }
        catch (Exception ex)
        {
            await Fail(ex);
        }
    }

    private async Task DownloadUpdate(VersionInfo updateInfo)
    {
        IsInstalling = true;
        try
        {
            var tempFolder = Path.Combine(Path.GetTempPath(), "SecVaultUpdater");
            var installDir = AppContext.BaseDirectory;

            ProgressValue = 0;
            var updateZipPath = await UpdaterModel.DownloadAndUpdate(updateInfo.DownloadUrl, tempFolder,
                progress => Dispatcher.UIThread.Post(() => ProgressValue = progress));

            try
            {
                await Install(updateInfo, updateZipPath, installDir);
            }
            finally
            {
                UpdaterModel.DeleteQuietly(updateZipPath);
            }

            LaunchMainApp();
        }
        finally
        {
            IsInstalling = false;
        }
    }

    private async Task Install(VersionInfo updateInfo, string updateZipPath, string installDir)
    {
        UpdateState = UpdateState.Verifying;
        await Task.Run(() => UpdaterModel.VerifyChecksum(updateZipPath, updateInfo.Sha256));

        // SecVault's Java runtime keeps its files open, so wait for it to close instead of failing halfway
        // through overwriting them.
        if (UpdaterModel.IsAppRunning(installDir))
        {
            UpdateState = UpdateState.WaitingForApp;
            while (UpdaterModel.IsAppRunning(installDir))
            {
                await Task.Delay(TimeSpan.FromSeconds(1));
            }
        }

        UpdateState = UpdateState.Installing;
        await Task.Run(() => UpdaterModel.ExtractAndInstallWithRetry(updateZipPath, installDir));
        UpdateState = UpdateState.InstallationComplete;
    }

    /// <summary>"0.0.0" means app.json is missing, so the installed version isn't known.</summary>
    private static string Display(string version) => version == "0.0.0" ? "unknown" : version;

    private async Task Fail(Exception ex)
    {
        Console.WriteLine(ex.ToString());
        var log = WriteLog(ex);
        // Some exceptions have no message (a missing file reports only its name), so never show a blank error.
        var message = string.IsNullOrWhiteSpace(ex.Message) ? ex.GetType().Name : ex.Message;
        if (log != null) message += $"\n\nDetails: {log}";
        UpdateState = UpdateState.InstallationFailed;
        StatusText  = $"Update failed: {message}";
        await ShowErrorMessage(message);
    }

    /// <summary>Appends the full error to %TEMP%\SecVaultUpdater\updater.log (the updater has no console).</summary>
    private static string? WriteLog(Exception ex)
    {
        try
        {
            var folder = Path.Combine(Path.GetTempPath(), "SecVaultUpdater");
            Directory.CreateDirectory(folder);
            var path = Path.Combine(folder, "updater.log");
            File.AppendAllText(path, $"[{DateTime.Now:yyyy-MM-dd HH:mm:ss}] {ex}{Environment.NewLine}{Environment.NewLine}");
            return path;
        }
        catch (Exception)
        {
            return null;
        }
    }

    private static void LaunchMainApp()
    {
        // SecVault reads application-prod.yaml and its database from its install folder.
        Process.Start(new ProcessStartInfo(Path.Combine(AppContext.BaseDirectory, "SecVault.exe"))
        {
            WorkingDirectory = AppContext.BaseDirectory
        });
        Environment.Exit(0);
    }
    
    private static async Task ShowErrorMessage(string message)
    {
        try
        {
            var messageBox = MessageBoxManager.GetMessageBoxStandard(title: "SecVault update failed", text: message);
            await messageBox.ShowAsync();
        }
        catch (Exception ex)
        {
            // The status line already shows the error; never let the dialog itself take the updater down.
            Console.WriteLine($"Failed to show error dialog: {ex.Message}");
        }
    }
    
}