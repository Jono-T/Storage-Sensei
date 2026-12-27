package com.example;

interface IShellService {
    void destroy() = 16777114;
    boolean deletePath(String path) = 1;
    String listDirectory(String path) = 2;
    boolean pathExists(String path) = 3;
    int startScan(String rootPath) = 4;
    String nextScanChunk(int scanId, int maxLines) = 5;
    void closeScan(int scanId) = 6;
    int getUid() = 7;
    boolean deleteEmptyDirectory(String path) = 8;
    String listPackages() = 9;
    String getDiskStats() = 10;
    boolean trimCaches(long targetBytes) = 11;
    boolean forceStopPackage(String packageName) = 12;
    boolean uninstallPackage(String packageName) = 13;
    boolean clearExternalAppCache(String packageName) = 14;
    long getDirectorySizeBytes(String path) = 15;
    String listSubdirectorySizes(String parentPath) = 16;
    String listExternalCacheSizes() = 17;
    String getDirectoryPreview(String path) = 18;
}
