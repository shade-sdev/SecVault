using Avalonia;
using Avalonia.ReactiveUI;
using System;

namespace SecVaultUpdater;

sealed class Program
{
    // Initialization code. Don't use any Avalonia, third-party APIs or any
    // SynchronizationContext-reliant code before AppMain is called: things aren't initialized
    // yet and stuff might break.
    [STAThread]
    public static void Main(string[] args)
    {
        // Two updaters would download into the same update.zip and break each other's install, so a second
        // launch (a double-click on the shortcut) just exits.
        using var single = new System.Threading.Mutex(true, @"Local\SecVaultUpdater", out var first);
        if (!first) return;

        Models.UpdaterModel.CleanupOldExecutable();
        BuildAvaloniaApp().StartWithClassicDesktopLifetime(args);
    }

    // Avalonia configuration, don't remove; also used by visual designer.
    public static AppBuilder BuildAvaloniaApp()
        => AppBuilder.Configure<App>()
                     .UsePlatformDetect()
                     .WithInterFont()
                     .LogToTrace()
                     .UseReactiveUI();
}