const fs = require('node:fs');
const path = require('node:path');
const mysql = require('mysql2/promise');

let pool;
let cache = { users: [], menu: [], orders: [], restaurants: [] };
let writeQueue = Promise.resolve();
let revokedTokenIds = new Set();

function normalizeDatabase(database) {
  return {
    users: Array.isArray(database?.users) ? database.users : [],
    menu: Array.isArray(database?.menu) ? database.menu : [],
    orders: Array.isArray(database?.orders) ? database.orders : [],
    restaurants: Array.isArray(database?.restaurants) ? database.restaurants : []
  };
}

async function createSchema() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS users (
      id VARCHAR(36) PRIMARY KEY,
      name VARCHAR(200) NOT NULL,
      email VARCHAR(320) NOT NULL UNIQUE,
      role VARCHAR(30) NOT NULL DEFAULT 'user',
      approval_status VARCHAR(30),
      auth_provider VARCHAR(30),
      salt VARCHAR(128),
      password_hash VARCHAR(128),
      phone VARCHAR(40),
      location VARCHAR(200),
      last_seen DATETIME NULL,
      created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
    ) ENGINE=InnoDB
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS user_wallets (
      user_id VARCHAR(36) PRIMARY KEY,
      balance DECIMAL(12,2) NOT NULL DEFAULT 0,
      updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
      CONSTRAINT fk_wallet_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    ) ENGINE=InnoDB
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS restaurants (
      id VARCHAR(36) PRIMARY KEY,
      name VARCHAR(200) NOT NULL,
      address VARCHAR(500),
      created_at DATETIME NULL
    ) ENGINE=InnoDB
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS menu_items (
      id INT PRIMARY KEY,
      name VARCHAR(200) NOT NULL,
      description TEXT,
      price DECIMAL(12,2) NOT NULL,
      category VARCHAR(100)
    ) ENGINE=InnoDB
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS orders (
      id VARCHAR(36) PRIMARY KEY,
      user_id VARCHAR(36),
      restaurant_id VARCHAR(36),
      customer_name VARCHAR(200) NOT NULL,
      items JSON NOT NULL,
      total DECIMAL(12,2) NOT NULL,
      status VARCHAR(30) NOT NULL DEFAULT 'current',
      delivery_agent_id VARCHAR(36),
      delivery_agent_name VARCHAR(200),
      accepted_at DATETIME NULL,
      created_at DATETIME NULL,
      CONSTRAINT fk_order_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL,
      CONSTRAINT fk_order_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants(id) ON DELETE SET NULL
    ) ENGINE=InnoDB
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS revoked_api_tokens (
      token_id VARCHAR(36) PRIMARY KEY,
      expires_at DATETIME NOT NULL,
      revoked_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
    ) ENGINE=InnoDB
  `);
}

async function loadDatabase() {
  const [userRows] = await pool.query('SELECT * FROM users');
  const [walletRows] = await pool.query('SELECT user_id, balance FROM user_wallets');
  const [menuRows] = await pool.query('SELECT * FROM menu_items ORDER BY id');
  const [restaurantRows] = await pool.query('SELECT * FROM restaurants');
  const [orderRows] = await pool.query('SELECT * FROM orders');
  const wallets = Object.fromEntries(walletRows.map((row) => [row.user_id, Number(row.balance)]));

  return normalizeDatabase({
    users: userRows.map((row) => ({
      id: row.id,
      name: row.name,
      email: row.email,
      role: row.role,
      approvalStatus: row.approval_status,
      authProvider: row.auth_provider,
      salt: row.salt,
      passwordHash: row.password_hash,
      phone: row.phone || '',
      location: row.location || '',
      lastSeen: row.last_seen ? new Date(row.last_seen).toISOString() : undefined,
      walletBalance: wallets[row.id] || 0
    })),
    menu: menuRows.map((row) => ({
      id: row.id, name: row.name, description: row.description || '', price: Number(row.price), category: row.category
    })),
    restaurants: restaurantRows.map((row) => ({
      id: row.id, name: row.name, address: row.address || '', createdAt: row.created_at ? new Date(row.created_at).toISOString() : undefined
    })),
    orders: orderRows.map((row) => ({
      id: row.id,
      userId: row.user_id,
      restaurantId: row.restaurant_id,
      customerName: row.customer_name,
      items: typeof row.items === 'string' ? JSON.parse(row.items) : row.items,
      total: Number(row.total),
      status: row.status,
      deliveryAgentId: row.delivery_agent_id,
      deliveryAgentName: row.delivery_agent_name,
      acceptedAt: row.accepted_at ? new Date(row.accepted_at).toISOString() : undefined,
      createdAt: row.created_at ? new Date(row.created_at).toISOString() : undefined
    }))
  });
}

async function persistDatabase(database) {
  const connection = await pool.getConnection();
  try {
    await connection.beginTransaction();
    await connection.query('DELETE FROM orders');
    await connection.query('DELETE FROM user_wallets');
    await connection.query('DELETE FROM users');
    await connection.query('DELETE FROM menu_items');
    await connection.query('DELETE FROM restaurants');

    for (const restaurant of database.restaurants) {
      await connection.query(
        'INSERT INTO restaurants (id, name, address, created_at) VALUES (?, ?, ?, ?)',
        [restaurant.id, restaurant.name, restaurant.address || '', restaurant.createdAt ? new Date(restaurant.createdAt) : null]
      );
    }
    for (const item of database.menu) {
      await connection.query(
        'INSERT INTO menu_items (id, name, description, price, category) VALUES (?, ?, ?, ?, ?)',
        [item.id, item.name, item.description || '', item.price, item.category || 'Mains']
      );
    }
    for (const user of database.users) {
      await connection.query(
        `INSERT INTO users
          (id, name, email, role, approval_status, auth_provider, salt, password_hash, phone, location, last_seen)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        [user.id, user.name, user.email, user.role || 'user', user.approvalStatus || null,
         user.authProvider || null, user.salt || null, user.passwordHash || null,
         user.phone || '', user.location || '', user.lastSeen ? new Date(user.lastSeen) : null]
      );
      await connection.query(
        'INSERT INTO user_wallets (user_id, balance) VALUES (?, ?)',
        [user.id, Number(user.walletBalance) || 0]
      );
    }
    for (const order of database.orders) {
      await connection.query(
        `INSERT INTO orders
          (id, user_id, restaurant_id, customer_name, items, total, status, delivery_agent_id, delivery_agent_name, accepted_at, created_at)
         VALUES (?, ?, ?, ?, CAST(? AS JSON), ?, ?, ?, ?, ?, ?)`,
        [order.id, order.userId || null, order.restaurantId || null, order.customerName,
         JSON.stringify(order.items || []), Number(order.total) || 0, order.status || 'current',
         order.deliveryAgentId || null, order.deliveryAgentName || null,
         order.acceptedAt ? new Date(order.acceptedAt) : null,
         order.createdAt ? new Date(order.createdAt) : null]
      );
    }
    await connection.commit();
  } catch (error) {
    await connection.rollback();
    throw error;
  } finally {
    connection.release();
  }
}

async function initializeDatabase() {
  pool = mysql.createPool({
    host: process.env.MYSQL_HOST || 'localhost',
    port: Number(process.env.MYSQL_PORT || 3306),
    user: process.env.MYSQL_USER,
    password: process.env.MYSQL_PASSWORD,
    database: process.env.MYSQL_DATABASE || 'restuarent',
    waitForConnections: true,
    connectionLimit: 10,
    charset: 'utf8mb4'
  });

  await createSchema();

  const [tableRows] = await pool.query(
    `SELECT TABLE_NAME FROM information_schema.TABLES
     WHERE TABLE_SCHEMA = ? AND TABLE_NAME IN ('users', 'orders')`,
    [process.env.MYSQL_DATABASE || 'restuarent']
  );
  const [userRows] = await pool.query('SELECT COUNT(*) AS count FROM users');
  if (tableRows.length === 2 && userRows[0].count === 0) {
    const [stateRows] = await pool.query('SELECT data FROM app_state WHERE id = 1').catch(() => [[]]);
    if (stateRows.length > 0) {
      cache = normalizeDatabase(stateRows[0].data);
      await persistDatabase(cache);
      console.log('Migrated existing application data into MySQL tables.');
    } else {
      const legacyPath = path.join(__dirname, 'data', 'database.json');
      if (fs.existsSync(legacyPath)) {
        cache = normalizeDatabase(JSON.parse(fs.readFileSync(legacyPath, 'utf8')));
        await persistDatabase(cache);
        console.log('Migrated database.json into MySQL tables.');
      }
    }
  }
  cache = await loadDatabase();
  const [revokedRows] = await pool.query(
    'SELECT token_id FROM revoked_api_tokens WHERE expires_at > CURRENT_TIMESTAMP'
  );
  revokedTokenIds = new Set(revokedRows.map((row) => row.token_id));
}

function readDatabase() {
  return cache;
}

function writeDatabase(database) {
  cache = normalizeDatabase(database);
  writeQueue = writeQueue
    .then(() => persistDatabase(cache))
    .catch((error) => console.error('MySQL write failed:', error));
}

function isTokenRevoked(tokenId) {
  return revokedTokenIds.has(tokenId);
}

async function revokeToken(tokenId, expiresAt) {
  await pool.query(
    'INSERT IGNORE INTO revoked_api_tokens (token_id, expires_at) VALUES (?, ?)',
    [tokenId, expiresAt]
  );
  revokedTokenIds.add(tokenId);
}

async function verifyDatabase() {
  const [rows] = await pool.query(
    `SELECT COUNT(*) AS tableCount FROM information_schema.tables
     WHERE table_schema = ? AND table_name IN ('users', 'orders', 'user_wallets')`,
    [process.env.MYSQL_DATABASE || 'restuarent']
  );
  return rows[0].tableCount === 3;
}

module.exports = {
  initializeDatabase,
  readDatabase,
  writeDatabase,
  isTokenRevoked,
  revokeToken,
  verifyDatabase
};
