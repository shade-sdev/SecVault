using System;
using System.Diagnostics;
using System.IO;
using System.Reactive;
using System.Threading.Tasks;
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
        Task.Run(CheckForUpdates);
    }

    private async Task CheckForUpdates()
    {
        try
        {
            UpdateState = UpdateState.CheckingUpdates;
            var updateInfo = await UpdaterModel.GetUpdateInfo(UpdaterModel.UpdateJsonUrl);

            if (Version.Parse(updateInfo.Version) > Version.Parse(UpdaterModel.GetCurrentVersion()))
            {
                // Refuse before downloading anything if update.json isn't signed with the release key.
                UpdaterModel.VerifySignature(updateInfo);
                UpdateState = UpdateState.UpdateFound;
                await DownloadUpdate(updateInfo);
            }
            else
            {
                UpdateState = UpdateState.UpToDate;
                LaunchMainApp();
            }
        }
        catch (Exception ex)
        {
            await ShowErrorMessage(ex.Message);
            Console.WriteLine(ex.Message, ex.StackTrace);
            StatusText = $"Error: {ex.Message}";
        }
    }

    private async Task DownloadUpdate(VersionInfo updateInfo)
    {
        try
        {
            IsInstalling = true;
            var tempFolder = Path.Combine(Path.GetTempPath(), "SecVaultUpdater");
            
            if (!Directory.Exists(tempFolder))
            {
                Directory.CreateDirectory(tempFolder);
            }
            
            var updateZipPath = Path.Combine(tempFolder, "update.zip");
            await UpdaterModel.DownloadAndUpdate(updateInfo.DownloadUrl, tempFolder, progress => ProgressValue = progress);
            UpdaterModel.VerifyChecksum(updateZipPath, updateInfo.Sha256);
            
            UpdaterModel.ExtractAndInstall(updateZipPath, AppContext.BaseDirectory);
            UpdateState = UpdateState.InstallationComplete;

            if (File.Exists(updateZipPath))
            {
                try
                {
                    File.Delete(updateZipPath);
                }
                catch (Exception ex)
                {
                    await ShowErrorMessage(ex.Message);
                    Console.WriteLine($"Failed to delete update.zip: {ex.Message}");
                }
            }
            
            LaunchMainApp();
        }
        catch (Exception ex)
        {
            await ShowErrorMessage(ex.Message);
            Console.WriteLine(ex.Message, ex.StackTrace);
            UpdateState = UpdateState.InstallationComplete;
        }
        finally
        {
            IsInstalling = false;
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
        var messageBox = MessageBoxManager.GetMessageBoxStandard(title: "Error", text: message);
        await messageBox.ShowAsync();
    }
    
}