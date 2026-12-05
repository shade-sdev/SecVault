using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Threading.Tasks;
using Newtonsoft.Json;

namespace SecVaultUpdater.Models;

public static class UpdaterModel
{

    /// <summary>
    /// The signed update.json attached to the latest GitHub release. CI uploads it with every release, so a new
    /// version is offered as soon as its release is published. (Updaters before 0.6.1 read update.json from master.)
    /// </summary>
    public const string UpdateJsonUrl =
        "https://github.com/shade-sdev/SecVault/releases/latest/download/update.json";

    private static readonly HttpClient Client = new();

    public static async Task<VersionInfo> GetUpdateInfo(string url)
    {
        var json   = await Client.GetStringAsync(url);
        return JsonConvert.DeserializeObject<VersionInfo>(json) ??
               throw new InvalidOperationException();
    }

    /// <summary>
    /// Downloads the release zip into <paramref name="destinationFolder"/> and returns its path. Each run writes
    /// its own file: a fixed name (update.zip) could still be open in an older updater, an antivirus scan or an
    /// earlier run that hasn't exited, which made the download fail with "being used by another process".
    /// </summary>
    public static async Task<string> DownloadAndUpdate(string      downloadUrl,
                                                       string      destinationFolder,
                                                       Action<int> progressCallback)
    {
        if (!Uri.TryCreate(downloadUrl, UriKind.Absolute, out var uri) || uri.Scheme != Uri.UriSchemeHttps)
        {
            throw new InvalidOperationException("Refusing to download an update over a non-HTTPS URL.");
        }

        Directory.CreateDirectory(destinationFolder);
        DeleteStaleDownloads(destinationFolder);

        var zipFilePath = Path.Combine(destinationFolder, $"update-{Guid.NewGuid():N}.zip");

        try
        {
            using var response = await Client.GetAsync(uri, HttpCompletionOption.ResponseHeadersRead);
            response.EnsureSuccessStatusCode();

            var totalBytes = response.Content.Headers.ContentLength ?? 0;
            var buffer     = new byte[8192];

            await using var stream     = await response.Content.ReadAsStreamAsync();
            await using var fileStream = new FileStream(zipFilePath, FileMode.Create, FileAccess.Write, FileShare.None);

            int  bytesRead;
            long bytesDownloaded = 0;

            while ((bytesRead = await stream.ReadAsync(buffer)) > 0)
            {
                await fileStream.WriteAsync(buffer.AsMemory(0, bytesRead));
                bytesDownloaded += bytesRead;

                if (totalBytes > 0)
                {
                    progressCallback((int)((bytesDownloaded / (double)totalBytes) * 100));
                }
            }
        }
        catch (HttpRequestException ex)
        {
            DeleteQuietly(zipFilePath);
            throw new Exception($"Failed to download update: {ex.Message}", ex);
        }
        catch (IOException ex)
        {
            DeleteQuietly(zipFilePath);
            throw new Exception($"Failed to write update file: {ex.Message}", ex);
        }

        return zipFilePath;
    }

    /// <summary>
    /// Removes zips left by earlier runs (including update.zip from updaters before 0.7.5). One still in use is
    /// skipped; it is removed on a later run.
    /// </summary>
    private static void DeleteStaleDownloads(string folder)
    {
        foreach (var file in Directory.EnumerateFiles(folder, "update*.zip"))
        {
            DeleteQuietly(file);
        }
    }

    public static void DeleteQuietly(string path)
    {
        try
        {
            File.Delete(path);
        }
        catch (Exception ex)
        {
            Console.WriteLine($"Failed to delete {path}: {ex.Message}");
        }
    }

    /// <summary>
    /// Checks the downloaded zip against the SHA-256 published in update.json.
    /// </summary>
    /// <summary>
    /// Public half of the release signing key (ECDSA P-256). scripts/sign-update.ps1 signs update.json with the
    /// private half, which only CI (the UPDATE_SIGNING_KEY secret) has, so a changed update.json or release is rejected.
    /// </summary>
    private const string UpdateSigningPublicKey = """
        -----BEGIN PUBLIC KEY-----
        MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEAT/8wi6pDzB2VmK2C9TCdnAnWNYC
        8nXs//UeWI/1334RBrMu1xhnkrbt7ZSoNQn1g96/xyGd+sAwVs1pKu6+JA==
        -----END PUBLIC KEY-----
        """;

    /// <summary>
    /// Checks the update.json signature over "Version\nDownloadUrl\nSha256".
    /// </summary>
    public static void VerifySignature(VersionInfo info)
    {
        if (string.IsNullOrWhiteSpace(info.Signature) || string.IsNullOrWhiteSpace(info.Sha256))
        {
            throw new InvalidOperationException("The update is not signed, so it was not installed.");
        }

        var payload = Encoding.UTF8.GetBytes($"{info.Version}\n{info.DownloadUrl}\n{info.Sha256}");
        byte[] signature;
        try
        {
            signature = Convert.FromBase64String(info.Signature);
        }
        catch (FormatException)
        {
            throw new InvalidOperationException("The update signature is malformed, so it was not installed.");
        }

        using var ecdsa = ECDsa.Create();
        ecdsa.ImportFromPem(UpdateSigningPublicKey);
        if (!ecdsa.VerifyData(payload, signature, HashAlgorithmName.SHA256))
        {
            throw new InvalidOperationException("The update signature is invalid, so it was not installed.");
        }
    }

    public static void VerifyChecksum(string zipFilePath, string? expectedSha256)
    {
        if (string.IsNullOrWhiteSpace(expectedSha256))
        {
            throw new InvalidOperationException("The update has no SHA-256 checksum, so it was not installed.");
        }

        using var stream = File.OpenRead(zipFilePath);
        var actual = Convert.ToHexString(SHA256.HashData(stream));

        if (!string.Equals(actual, expectedSha256.Trim(), StringComparison.OrdinalIgnoreCase))
        {
            throw new InvalidOperationException("The downloaded update does not match its checksum, so it was not installed.");
        }
    }

    public static void ExtractAndInstall(string zipFilePath, string installDir)
    {
        // Windows locks a running executable, so overwriting SecVaultUpdater.exe from the zip would fail.
        // A running executable can still be renamed, so move it aside first.
        var currentExe = Environment.ProcessPath;
        var oldExe     = currentExe != null ? currentExe + ".old" : null;

        if (currentExe != null && File.Exists(currentExe))
        {
            if (File.Exists(oldExe)) File.Delete(oldExe!);
            File.Move(currentExe, oldExe!);
        }

        try
        {
            ZipFile.ExtractToDirectory(zipFilePath, installDir, true);
        }
        finally
        {
            // Restore the original executable if the update did not ship a new one (or extraction failed).
            if (currentExe != null && oldExe != null && !File.Exists(currentExe) && File.Exists(oldExe))
            {
                File.Move(oldExe, currentExe);
            }
        }
    }

    /// <summary>
    /// True while a SecVault started from <paramref name="installDir"/> is running. Its Java runtime keeps the
    /// files under app\ and runtime\ open, so the update can't be extracted until it closes.
    /// </summary>
    public static bool IsAppRunning(string installDir)
    {
        var appExe = Path.GetFullPath(Path.Combine(installDir, "SecVault.exe"));
        foreach (var process in Process.GetProcessesByName("SecVault"))
        {
            using (process)
            {
                try
                {
                    var path = process.MainModule?.FileName;
                    if (path == null || string.Equals(Path.GetFullPath(path), appExe, StringComparison.OrdinalIgnoreCase))
                        return true;
                }
                catch (Exception)
                {
                    // Can't read the path (another user's process): assume it's ours rather than fail mid-extract.
                    return true;
                }
            }
        }
        return false;
    }

    /// <summary>
    /// Runs <see cref="ExtractAndInstall"/>, retrying a few times when a file is briefly locked (antivirus scans
    /// new files, and SecVault's runtime can take a moment to release its files after it exits).
    /// </summary>
    public static async Task ExtractAndInstallWithRetry(string zipFilePath, string installDir, int attempts = 5)
    {
        for (var attempt = 1; ; attempt++)
        {
            try
            {
                ExtractAndInstall(zipFilePath, installDir);
                return;
            }
            catch (IOException) when (attempt < attempts)
            {
                await Task.Delay(TimeSpan.FromSeconds(2));
            }
            catch (UnauthorizedAccessException) when (attempt < attempts)
            {
                await Task.Delay(TimeSpan.FromSeconds(2));
            }
        }
    }

    public static void CleanupOldExecutable()
    {
        try
        {
            var currentExe = Environment.ProcessPath;
            if (currentExe == null) return;

            var oldExe = currentExe + ".old";
            if (File.Exists(oldExe)) File.Delete(oldExe);
        }
        catch (Exception ex)
        {
            Console.WriteLine($"Failed to delete old updater executable: {ex.Message}");
        }
    }

    public static string GetCurrentVersion()
    {
        try
        {
            var jsonPath = Path.Combine(AppContext.BaseDirectory, "app.json");
            if (!File.Exists(jsonPath)) return "0.0.0";
            var json    = File.ReadAllText(jsonPath);
            var appInfo = JsonConvert.DeserializeObject<AppInfo>(json);
            return appInfo?.Version ?? "0.0.0";
        }
        catch (Exception ex)
        {
            Console.WriteLine($"Error reading version file: {ex.Message}");
            return "0.0.0";
        }
    }
    
}