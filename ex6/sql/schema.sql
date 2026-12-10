-- Smart Campus Parking - Exercise 6 Schema
-- Run this script in MySQL Workbench or IntelliJ Database Tool Window

CREATE DATABASE IF NOT EXISTS smart_campus_parking
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE smart_campus_parking;

DROP TABLE IF EXISTS parking_spots;

CREATE TABLE parking_spots (
    spot_id     VARCHAR(10) PRIMARY KEY,
    zone_name   VARCHAR(20) NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    reserved_by VARCHAR(50) NULL,
    version     INT         NOT NULL DEFAULT 1
);

INSERT INTO parking_spots (spot_id, zone_name, status, reserved_by, version) VALUES
    ('A-01',  'ZONE_A',  'AVAILABLE', NULL, 1),
    ('A-02',  'ZONE_A',  'AVAILABLE', NULL, 1),
    ('A-03',  'ZONE_A',  'AVAILABLE', NULL, 1),
    ('EV-01', 'ZONE_EV', 'AVAILABLE', NULL, 1),
    ('EV-02', 'ZONE_EV', 'AVAILABLE', NULL, 1),
    ('EV-03', 'ZONE_EV', 'AVAILABLE', NULL, 1);

SELECT * FROM parking_spots ORDER BY spot_id;
