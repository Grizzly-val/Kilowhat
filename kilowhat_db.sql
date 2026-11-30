-- phpMyAdmin SQL Dump
-- version 5.2.3
-- https://www.phpmyadmin.net/
--
-- Host: 127.0.0.1
-- Generation Time: Nov 30, 2026 at 09:56 AM
-- Server version: 10.11.16-MariaDB
-- PHP Version: 8.5.12

SET SQL_MODE = "NO_AUTO_VALUE_ON_ZERO";
START TRANSACTION;
SET time_zone = "+00:00";


/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!40101 SET NAMES utf8mb4 */;

--
-- Database: `kilowhat_db`
--

-- --------------------------------------------------------

--
-- Table structure for table `appliances`
--

USE `kilowhat_db`;

CREATE TABLE `appliances` (
  `appliance_rfid` varchar(50) NOT NULL,
  `custom_name` varchar(100) DEFAULT NULL,
  `group_id` int(11) DEFAULT NULL,
  `created_at` timestamp NULL DEFAULT current_timestamp()
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

--
-- Dumping data for table `appliances`
--

INSERT INTO `appliances` (`appliance_rfid`, `custom_name`, `group_id`, `created_at`) VALUES
('0460b65aa31c91', 'Charger ni Vinz', NULL, '2026-11-30 08:20:42'),
('1DB8B31E', NULL, 3, '2026-11-12 07:46:18'),
('app_01', NULL, 1, '2026-11-08 13:29:12'),
('D1A7BE66', NULL, 3, '2026-11-12 08:22:59');

-- --------------------------------------------------------

--
-- Table structure for table `groups`
--

CREATE TABLE `groups` (
  `group_id` int(11) NOT NULL,
  `group_name` varchar(100) NOT NULL,
  `created_at` timestamp NULL DEFAULT current_timestamp()
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

--
-- Dumping data for table `groups`
--

INSERT INTO `groups` (`group_id`, `group_name`, `created_at`) VALUES
(1, 'Kay Maria', '2026-11-08 13:29:12'),
(2, 'Laptop to ni Pol', '2026-11-12 07:46:18'),
(3, 'mga gamit ni lanz', '2026-11-12 08:22:59');

-- --------------------------------------------------------

--
-- Table structure for table `outlets`
--

CREATE TABLE `outlets` (
  `outlet_id` varchar(50) NOT NULL,
  `custom_name` varchar(100) DEFAULT NULL,
  `created_at` timestamp NULL DEFAULT current_timestamp()
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

--
-- Dumping data for table `outlets`
--

INSERT INTO `outlets` (`outlet_id`, `custom_name`, `created_at`) VALUES
('OUTLET_NODE_01', 'Port ni Lanz', '2026-11-08 13:22:31');

-- --------------------------------------------------------

--
-- Table structure for table `sessions`
--

CREATE TABLE `sessions` (
  `session_id` int(11) NOT NULL,
  `outlet_id` varchar(50) DEFAULT NULL,
  `appliance_rfid` varchar(50) DEFAULT NULL,
  `start_timestamp` datetime NOT NULL,
  `end_timestamp` datetime NOT NULL,
  `total_wh_consumed` decimal(10,3) NOT NULL,
  `created_at` timestamp NULL DEFAULT current_timestamp()
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

--
-- Dumping data for table `sessions`
--

INSERT INTO `sessions` (`session_id`, `outlet_id`, `appliance_rfid`, `start_timestamp`, `end_timestamp`, `total_wh_consumed`, `created_at`) VALUES
(1, 'OUTLET_NODE_01', 'app_01', '2026-11-08 13:22:25', '2026-11-08 13:22:26', 0.060, '2026-11-08 13:22:31'),
(2, 'OUTLET_NODE_01', 'app_01', '2026-11-08 13:24:38', '2026-11-08 13:26:18', 5.755, '2026-11-08 13:26:23'),
(3, 'OUTLET_NODE_01', '1DB8B31E', '2026-11-12 07:44:23', '2026-11-12 07:44:50', 2.380, '2026-11-12 07:44:55'),
(4, 'OUTLET_NODE_01', '1DB8B31E', '2026-11-12 07:46:27', '2026-11-12 07:47:26', 5.195, '2026-11-12 07:47:31'),
(5, 'OUTLET_NODE_01', '1DB8B31E', '2026-11-12 08:18:44', '2026-11-12 08:19:41', 5.097, '2026-11-12 08:19:47'),
(6, 'OUTLET_NODE_01', 'D1A7BE66', '2026-11-12 08:21:45', '2026-11-12 08:22:35', 6.435, '2026-11-12 08:22:41'),
(7, 'OUTLET_NODE_01', 'unknown_id', '2026-11-19 14:09:29', '2026-11-19 14:10:24', 8.847, '2026-11-19 14:10:30'),
(8, 'OUTLET_NODE_01', 'unknown_id', '2026-11-19 14:10:36', '2026-11-19 14:10:43', 1.254, '2026-11-19 14:10:49'),
(9, 'OUTLET_NODE_01', 'unknown_id', '2026-11-19 14:11:41', '2026-11-19 14:12:22', 6.799, '2026-11-19 14:12:28'),
(10, 'OUTLET_NODE_01', 'unknown_id', '2026-11-19 14:12:36', '2026-11-19 14:13:30', 8.844, '2026-11-19 14:13:36'),
(11, 'OUTLET_NODE_01', 'unknown_id', '2026-11-19 14:19:26', '2026-11-19 14:20:15', 6.576, '2026-11-19 14:20:21'),
(12, 'OUTLET_NODE_01', 'unknown_id', '2026-11-19 14:22:05', '2026-11-19 14:22:22', 1.400, '2026-11-19 14:22:28'),
(13, 'OUTLET_NODE_01', 'unknown_id', '2026-11-19 14:29:06', '2026-11-19 14:29:09', 0.464, '2026-11-19 14:29:15'),
(14, 'OUTLET_NODE_01', 'unknown_id', '2026-11-25 05:40:54', '2026-11-25 05:41:30', 5.871, '2026-11-25 05:41:36'),
(15, 'OUTLET_NODE_01', 'unknown_id', '2026-11-25 10:52:36', '2026-11-25 10:53:41', 1.000, '2026-11-25 10:53:42'),
(16, 'OUTLET_NODE_01', 'unknown_id', '2026-11-25 10:56:04', '2026-11-25 11:00:08', 4.000, '2026-11-25 11:00:08'),
(17, 'OUTLET_NODE_01', 'unknown_id', '2026-11-25 11:01:09', '2026-11-25 11:01:24', 1.000, '2026-11-25 11:01:24'),
(18, 'OUTLET_NODE_01', '1DB8B31E', '2026-11-25 11:02:15', '2026-11-25 11:03:16', 1.000, '2026-11-25 11:03:16'),
(19, 'OUTLET_NODE_01', '0460B65AA31C91', '2026-11-30 07:55:42', '2026-11-30 07:56:00', 1.000, '2026-11-30 07:55:59'),
(20, 'OUTLET_NODE_01', '1DB8B31E', '2026-11-30 08:35:46', '2026-11-30 08:37:00', 1.000, '2026-11-30 08:37:00');

--
-- Indexes for dumped tables
--

--
-- Indexes for table `appliances`
--
ALTER TABLE `appliances`
  ADD PRIMARY KEY (`appliance_rfid`),
  ADD KEY `group_id` (`group_id`);

--
-- Indexes for table `groups`
--
ALTER TABLE `groups`
  ADD PRIMARY KEY (`group_id`),
  ADD UNIQUE KEY `group_name` (`group_name`);

--
-- Indexes for table `outlets`
--
ALTER TABLE `outlets`
  ADD PRIMARY KEY (`outlet_id`);

--
-- Indexes for table `sessions`
--
ALTER TABLE `sessions`
  ADD PRIMARY KEY (`session_id`),
  ADD KEY `outlet_id` (`outlet_id`);

--
-- AUTO_INCREMENT for dumped tables
--

--
-- AUTO_INCREMENT for table `groups`
--
ALTER TABLE `groups`
  MODIFY `group_id` int(11) NOT NULL AUTO_INCREMENT, AUTO_INCREMENT=4;

--
-- AUTO_INCREMENT for table `sessions`
--
ALTER TABLE `sessions`
  MODIFY `session_id` int(11) NOT NULL AUTO_INCREMENT, AUTO_INCREMENT=21;

--
-- Constraints for dumped tables
--

--
-- Constraints for table `appliances`
--
ALTER TABLE `appliances`
  ADD CONSTRAINT `appliances_ibfk_1` FOREIGN KEY (`group_id`) REFERENCES `groups` (`group_id`) ON DELETE SET NULL;

--
-- Constraints for table `sessions`
--
ALTER TABLE `sessions`
  ADD CONSTRAINT `sessions_ibfk_1` FOREIGN KEY (`outlet_id`) REFERENCES `outlets` (`outlet_id`) ON DELETE SET NULL;
COMMIT;

/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
