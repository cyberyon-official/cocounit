-- Copyright 2026-present Cyberyon
--
-- Licensed under the Apache License, Version 2.0 (the "License");
-- you may not use this file except in compliance with the License.
-- You may obtain a copy of the License at
--
--     http://www.apache.org/licenses/LICENSE-2.0
--
-- Unless required by applicable law or agreed to in writing, software
-- distributed under the License is distributed on an "AS IS" BASIS,
-- WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
-- See the License for the specific language governing permissions and
-- limitations under the License.

CREATE TABLE IF NOT EXISTS Segment(
    id INTEGER PRIMARY KEY,
    parentId INTEGER REFERENCES Segment,
    name TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('ROOT', 'DIRECTORY', 'ARCHIVE')),
    UNIQUE (parentId, name)
);

CREATE TABLE IF NOT EXISTS File(
    id INTEGER PRIMARY KEY,
    segmentId INTEGER NOT NULL REFERENCES Segment,
    name TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('CLASS', 'DATA')),
    UNIQUE (segmentId, name)
);

CREATE TABLE IF NOT EXISTS Checksum(
    id INTEGER PRIMARY KEY,
    fileId INTEGER NOT NULL REFERENCES File,
    value TEXT NOT NULL,
    UNIQUE (fileId, value)
);

CREATE TABLE IF NOT EXISTS Test(
    id INTEGER PRIMARY KEY,
    className TEXT NOT NULL,
    methodName TEXT NOT NULL,
    failing INTEGER NOT NULL DEFAULT 0 CHECK (failing IN (0, 1)),
    UNIQUE (className, methodName)
);

CREATE TABLE IF NOT EXISTS Dependency(
    testId INTEGER NOT NULL REFERENCES Test,
    checksumId INTEGER NOT NULL REFERENCES Checksum,
    PRIMARY KEY (testId, checksumId)
) WITHOUT ROWID;
