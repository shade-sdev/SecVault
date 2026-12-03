namespace SecVaultUpdater.Models;

public class VersionInfo
{
    public required string Version     { get; set; }
    public required string DownloadUrl { get; set; }

    /// <summary>SHA-256 of the release zip (hex). Updates without a matching hash are refused.</summary>
    public string? Sha256 { get; set; }

    /// <summary>ECDSA signature (base64) of Version, DownloadUrl and Sha256 joined by newlines, made with scripts/sign-update.ps1.</summary>
    public string? Signature { get; set; }
}