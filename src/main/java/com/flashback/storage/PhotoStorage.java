package com.flashback.storage;

import java.io.IOException;

public interface PhotoStorage {
    StoredPhoto store(byte[] image) throws IOException;

    PhotoContent read(String relativePath) throws IOException;

    void delete(String relativePath) throws IOException;
}
