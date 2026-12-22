package com.example;

interface IShellService {
    void destroy() = 16777114;
    String execCommand(String command) = 1;
    boolean deletePath(String path) = 2;
    String listDirectory(String path) = 3;
    boolean pathExists(String path) = 4;
    int startScan(String rootPath) = 5;
    String nextScanChunk(int scanId, int maxLines) = 6;
    void closeScan(int scanId) = 7;
    int getUid() = 8;
    boolean deleteEmptyDirectory(String path) = 9;
}
