-- The PostgreSQL image runs this file only when initializing an empty data directory.
\getenv catalog_password CATALOG_DB_PASSWORD
\getenv order_password ORDER_DB_PASSWORD
\getenv payment_password PAYMENT_DB_PASSWORD
\getenv license_password LICENSE_DB_PASSWORD
\getenv analytics_password ANALYTICS_DB_PASSWORD

CREATE ROLE catalog_user LOGIN PASSWORD :'catalog_password';
CREATE DATABASE catalog_db OWNER catalog_user;

CREATE ROLE order_user LOGIN PASSWORD :'order_password';
CREATE DATABASE order_db OWNER order_user;

CREATE ROLE payment_user LOGIN PASSWORD :'payment_password';
CREATE DATABASE payment_db OWNER payment_user;

CREATE ROLE license_user LOGIN PASSWORD :'license_password';
CREATE DATABASE license_db OWNER license_user;

CREATE ROLE analytics_user LOGIN PASSWORD :'analytics_password';
CREATE DATABASE analytics_db OWNER analytics_user;
