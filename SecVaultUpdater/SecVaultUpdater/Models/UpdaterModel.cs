using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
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

    /// <summary>
    /// How long the update check may take. The updater runs every time SecVault is opened from its shortcut, so a
    /// slow or captive network must not hold SecVault up (HttpClient's own limit is 100 seconds).
    /// </summary>
    public static readonly TimeSpan CheckTimeout = TimeSpan.FromSeconds(10);

    public static async Task<VersionInfo> GetUpdateInfo(string url)
    {
        using var timeout = new CancellationTokenSource(CheckTimeout);
        var json   = await Client.GetStringAsync(url, timeout.Token);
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

    /// <summary>
    /// Extracts the release over <paramref name="installDir"/>.
    ///
    /// The running updater is never renamed or replaced. It is published as a single file, and .NET loads parts of
    /// itself (System.IO.Compression among them) out of that .exe on first use: renaming it first made every
    /// install fail with a FileNotFoundException that had no message. Releases carry the updater in
    /// app/resources, and SecVault copies it into place on its next start, so a root SecVaultUpdater.exe in the
    /// zip (older releases) is simply skipped.
    /// </summary>
    public static void ExtractAndInstall(string zipFilePath, string installDir)
    {
        var root       = Path.GetFullPath(installDir);
        var rootPrefix = root.EndsWith(Path.DirectorySeparatorChar) ? root : root + Path.DirectorySeparatorChar;
        var currentExe = Environment.ProcessPath is { } p ? Path.GetFullPath(p) : null;

        using var archive = ZipFile.OpenRead(zipFilePath);
        foreach (var entry in archive.Entries)
        {
            var target = Path.GetFullPath(Path.Combine(root, entry.FullName));
            if (!target.StartsWith(rootPrefix, StringComparison.OrdinalIgnoreCase))
            {
                throw new InvalidOperationException($"The update contains a path outside the install folder: {entry.FullName}");
            }

            // A directory entry ("app/resources/").
            if (entry.FullName.EndsWith('/') || entry.FullName.EndsWith('\\'))
            {
                Directory.CreateDirectory(target);
                continue;
            }

            if (currentExe != null && string.Equals(target, currentExe, StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }

            Directory.CreateDirectory(Path.GetDirectoryName(target)!);
            // jpackage and installers can leave files read-only, and Windows won't overwrite a read-only file.
            if (File.Exists(target))
            {
                var attributes = File.GetAttributes(target);
                if (attributes.HasFlag(FileAttributes.ReadOnly))
                {
                    File.SetAttributes(target, attributes & ~FileAttributes.ReadOnly);
                }
            }
            entry.ExtractToFile(target, overwrite: true);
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