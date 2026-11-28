const http = require('node:http');
const https = require('node:https');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const mysqlDatabase = require('./database');

const envPath = path.join(__dirname, '.env');
if (fs.existsSync(envPath)) {
  for (const line of fs.readFileSync(envPath, 'utf8').split(/\r?\n/)) {
    const match = line.match(/^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)\s*$/);
    if (match && process.env[match[1]] === undefined) process.env[match[1]] = match[2].replace(/^(?:"([\s\S]*)"|'([\s\S]*)')$/, (_, doubleQuoted, singleQuoted) => doubleQuoted ?? singleQuoted);
  }
}

const PORT = process.env.PORT || 3000;
const HTTPS_PORT = process.env.HTTPS_PORT || 3443;
const certificatePath = path.join(__dirname, 'certs', 'localhost.pfx');
const certificatePassword = process.env.HTTPS_CERT_PASSWORD || 'localhost-dev';
const jwtSecret = process.env.JWT_SECRET;
const jwtLifetimeSeconds = 7 * 24 * 60 * 60;
const recaptchaSecretKey = process.env.RECAPTCHA_SECRET_KEY;
const googleLoginCodes = new Map();
const googleClientId = process.env.GOOGLE_CLIENT_ID;
const googleClientSecret = process.env.GOOGLE_CLIENT_SECRET;
const googleRedirectUri = process.env.GOOGLE_REDIRECT_URI || `http://localhost:${PORT}/api/auth/google/callback`;
const adminEmail = (process.env.ADMIN_EMAIL || 'admin@tableandthyme.com').toLowerCase();
const adminPassword = process.env.ADMIN_PASSWORD || 'Admin@12345';

function readDatabase() {
  return mysqlDatabase.readDatabase();
}

function writeDatabase(database) {
  mysqlDatabase.writeDatabase(database);
}

function sendJson(response, statusCode, body) {
  response.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Headers': 'Content-Type',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS'
  });
  response.end(JSON.stringify(body));
}

function verifyCaptcha(token, remoteAddress) {
  const localAddress = ['127.0.0.1', '::1', '::ffff:127.0.0.1'].includes(remoteAddress);
  if (process.env.ALLOW_LOCAL_API_AUTH === 'true' && localAddress) return Promise.resolve(true);
  if (!recaptchaSecretKey || !token) return Promise.resolve(false);
  const verificationBody = new URLSearchParams({ secret: recaptchaSecretKey, response: token });
  if (remoteAddress) verificationBody.set('remoteip', remoteAddress);
  return new Promise((resolve) => {
    const verificationRequest = https.request({
      hostname: 'www.google.com', path: '/recaptcha/api/siteverify', method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'Content-Length': Buffer.byteLength(verificationBody.toString()) },
      timeout: 5000
    }, (verificationResponse) => {
      let responseBody = '';
      verificationResponse.on('data', (chunk) => { responseBody += chunk; });
      verificationResponse.on('end', () => {
        try { resolve(JSON.parse(responseBody).success === true); } catch { resolve(false); }
      });
    });
    verificationRequest.on('timeout', () => { verificationRequest.destroy(); resolve(false); });
    verificationRequest.on('error', () => resolve(false));
    verificationRequest.end(verificationBody.toString());
  });
}

function createAccessToken(subject, role) {
  const issuedAt = Math.floor(Date.now() / 1000);
  const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url');
  const payload = Buffer.from(JSON.stringify({
    sub: subject,
    role,
    jti: crypto.randomUUID(),
    iat: issuedAt,
    exp: issuedAt + jwtLifetimeSeconds
  })).toString('base64url');
  const unsignedToken = `${header}.${payload}`;
  const signature = crypto.createHmac('sha256', jwtSecret).update(unsignedToken).digest('base64url');
  return `${unsignedToken}.${signature}`;
}

function verifyAccessToken(token) {
  if (!jwtSecret || typeof token !== 'string') return null;
  const parts = token.split('.');
  if (parts.length !== 3) return null;

  try {
    const header = JSON.parse(Buffer.from(parts[0], 'base64url').toString('utf8'));
    const claims = JSON.parse(Buffer.from(parts[1], 'base64url').toString('utf8'));
    if (header.alg !== 'HS256' || typeof claims.sub !== 'string' ||
        typeof claims.jti !== 'string' || typeof claims.exp !== 'number' ||
        claims.exp <= Math.floor(Date.now() / 1000) ||
        mysqlDatabase.isTokenRevoked(claims.jti)) return null;

    const unsignedToken = `${parts[0]}.${parts[1]}`;
    const expectedSignature = crypto.createHmac('sha256', jwtSecret).update(unsignedToken).digest();
    const suppliedSignature = Buffer.from(parts[2], 'base64url');
    if (expectedSignature.length !== suppliedSignature.length ||
        !crypto.timingSafeEqual(expectedSignature, suppliedSignature)) return null;
    return claims;
  } catch {
    return null;
  }
}

function getAuthenticatedUser(request, database) {
  const authorization = request.headers.authorization || '';
  const token = authorization.startsWith('Bearer ') ? authorization.slice(7) : '';
  const claims = verifyAccessToken(token);
  if (!claims) return null;
  if (claims.role === 'admin' && claims.sub === 'admin') {
    return { id: 'admin', name: 'Administrator', email: adminEmail, role: 'admin' };
  }
  const user = database.users.find((candidate) => candidate.id === claims.sub);
  return user ? { ...user, role: user.role || 'user' } : null;
}

function readRequestBody(request, callback) {
  let requestBody = '';
  request.on('data', (chunk) => { requestBody += chunk; });
  request.on('end', () => {
    try {
      callback(null, JSON.parse(requestBody));
    } catch {
      callback(new Error('Request body must be valid JSON.'));
    }
  });
}

function publicUser(user) {
  return { id: user.id, name: user.name, email: user.email, role: user.role || 'user', approvalStatus: user.approvalStatus };
}

function accountUser(user) {
  return { ...publicUser(user), phone: user.phone || '', location: user.location || '', walletBalance: Number(user.walletBalance) || 0 };
}

function requireRole(request, response, database, role) {
  const user = getAuthenticatedUser(request, database);
  if (!user || user.role !== role || (role === 'delivery_agent' && user.approvalStatus !== 'approved')) {
    sendJson(response, 403, { error: 'You do not have permission to perform this action.' });
    return null;
  }
  return user;
}

function orderView(database, order) {
  const customer = database.users.find((user) => user.id === order.userId);
  const agent = database.users.find((user) => user.id === order.deliveryAgentId);
  const restaurant = database.restaurants.find((candidate) => candidate.id === order.restaurantId);
  return { ...order, customerEmail: customer?.email || '', deliveryAgentName: agent?.name || null, restaurantName: restaurant?.name || null };
}

function isValidGoogleEmail(email) {
  return /^[A-Z0-9.!#$%&'*+/=?^_{}|~-]+@(gmail\.com|googlemail\.com)$/i.test(email);
}

function redirect(response, location) {
  response.writeHead(302, { Location: location });
  response.end();
}

function googleRequest(options, body, callback) {
  const googleRequest = https.request(options, (googleResponse) => {
    let responseBody = '';
    googleResponse.on('data', (chunk) => { responseBody += chunk; });
    googleResponse.on('end', () => {
      try {
        const parsedBody = JSON.parse(responseBody);
        if (googleResponse.statusCode >= 400) callback(new Error(parsedBody.error_description || 'Google authentication failed.'));
        else callback(null, parsedBody);
      } catch {
        callback(new Error('Google returned an invalid response.'));
      }
    });
  });
  googleRequest.on('error', callback);
  if (body) googleRequest.write(body);
  googleRequest.end();
}

function createGoogleUser(database, googleUser) {
  const email = String(googleUser.email || '').trim().toLowerCase();
  if (!googleUser.email_verified || !isValidGoogleEmail(email)) return null;
  let user = database.users.find((candidate) => candidate.email === email);
  if (!user) {
    user = { id: crypto.randomUUID(), name: googleUser.name || email.split('@')[0], email, role: 'user', authProvider: 'google' };
    database.users.push(user);
    writeDatabase(database);
  }
  return user;
}

function handleRequest(request, response) {
  const pathname = new URL(request.url, 'http://localhost').pathname;

  if (request.method === 'OPTIONS') {
    sendJson(response, 204, {});
    return;
  }

  if (request.url === '/api/auth/status' && request.method === 'GET') {
    sendJson(response, 200, { hasUsers: readDatabase().users.length > 0 });
    return;
  }

  if (request.url === '/api/auth/agent/signup' && request.method === 'POST') {
    readRequestBody(request, (error, body) => {
      if (error) { sendJson(response, 400, { error: error.message }); return; }
      const name = String(body.name || '').trim();
      const email = String(body.email || '').trim().toLowerCase();
      const password = String(body.password || '');
      if (!name || !isValidGoogleEmail(email) || password.length < 6) {
        sendJson(response, 400, { error: 'Name, valid Gmail address, and a password of at least 6 characters are required.' });
        return;
      }
      const database = readDatabase();
      if (database.users.some((user) => user.email === email)) {
        sendJson(response, 409, { error: 'An account with that email already exists.' });
        return;
      }
      const salt = crypto.randomBytes(16).toString('hex');
      database.users.push({ id: crypto.randomUUID(), name, email, role: 'delivery_agent', approvalStatus: 'pending', salt, passwordHash: crypto.scryptSync(password, salt, 64).toString('hex') });
      writeDatabase(database);
      sendJson(response, 201, { message: 'Application submitted. An admin must approve your account.' });
    });
    return;
  }

  if (request.url === '/api/auth/agent/signin' && request.method === 'POST') {
    readRequestBody(request, async (error, body) => {
      if (error) { sendJson(response, 400, { error: error.message }); return; }
      if (!await verifyCaptcha(body.recaptchaToken, request.socket.remoteAddress)) { sendJson(response, 400, { error: 'Please complete the CAPTCHA and try again.', captchaInvalid: true }); return; }
      const email = String(body.email || '').trim().toLowerCase();
      const password = String(body.password || '');
      const database = readDatabase();
      const user = database.users.find((candidate) => candidate.email === email && candidate.role === 'delivery_agent');
      if (!user || user.approvalStatus !== 'approved') {
        sendJson(response, 403, { error: user?.approvalStatus === 'rejected' ? 'Your application was rejected.' : 'Your delivery agent account is waiting for admin approval.' });
        return;
      }
      const passwordHash = crypto.scryptSync(password, user.salt, 64).toString('hex');
      if (!crypto.timingSafeEqual(Buffer.from(passwordHash), Buffer.from(user.passwordHash))) { sendJson(response, 401, { error: 'Email or password is incorrect.' }); return; }
      user.lastSeen = new Date().toISOString();
      writeDatabase(database);
      const token = createAccessToken(user.id, 'delivery_agent');
      sendJson(response, 200, { token, user: accountUser(user) });
    });
    return;
  }

  if (request.url === '/api/auth/google' && request.method === 'GET') {
    if (!googleClientId || !googleClientSecret) {
      sendJson(response, 503, { error: 'Google sign-in is not configured.' });
      return;
    }
    const state = crypto.randomBytes(24).toString('hex');
    googleLoginCodes.set(`state:${state}`, Date.now() + 10 * 60 * 1000);
    const googleUrl = new URL('https://accounts.google.com/o/oauth2/v2/auth');
    googleUrl.search = new URLSearchParams({
      client_id: googleClientId,
      redirect_uri: googleRedirectUri,
      response_type: 'code',
      scope: 'openid email profile',
      state
    }).toString();
    redirect(response, googleUrl.toString());
    return;
  }

  if (request.url.startsWith('/api/auth/google/callback') && request.method === 'GET') {
    const callbackUrl = new URL(request.url, googleRedirectUri);
    const stateKey = `state:${callbackUrl.searchParams.get('state')}`;
    const stateExpiry = googleLoginCodes.get(stateKey);
    googleLoginCodes.delete(stateKey);
    if (!stateExpiry || stateExpiry < Date.now() || callbackUrl.searchParams.has('error')) {
      sendJson(response, 400, { error: 'Google sign-in failed or expired.' });
      return;
    }
    const tokenBody = new URLSearchParams({
      code: callbackUrl.searchParams.get('code'),
      client_id: googleClientId,
      client_secret: googleClientSecret,
      redirect_uri: googleRedirectUri,
      grant_type: 'authorization_code'
    }).toString();
    googleRequest({ hostname: 'oauth2.googleapis.com', path: '/token', method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'Content-Length': Buffer.byteLength(tokenBody) } }, tokenBody, (tokenError, tokenResponse) => {
      if (tokenError) { sendJson(response, 502, { error: tokenError.message }); return; }
      googleRequest({ hostname: 'openidconnect.googleapis.com', path: '/v1/userinfo', method: 'GET', headers: { Authorization: `Bearer ${tokenResponse.access_token}` } }, null, (userError, googleUser) => {
        if (userError) { sendJson(response, 502, { error: userError.message }); return; }
        const database = readDatabase();
        const user = createGoogleUser(database, googleUser);
        if (!user) { sendJson(response, 403, { error: 'Use a verified Gmail account to sign in.' }); return; }
        const token = createAccessToken(user.id, 'user');
        sendJson(response, 200, { token, user: accountUser(user) });
      });
    });
    return;
  }

  if (request.url === '/api/auth/signup' && request.method === 'POST') {
    readRequestBody(request, (error, body) => {
      if (error) { sendJson(response, 400, { error: error.message }); return; }
      const name = String(body.name || '').trim();
      const email = String(body.email || '').trim().toLowerCase();
      const password = String(body.password || '');
      if (!name || !email || password.length < 6) {
        sendJson(response, 400, { error: 'Name, email, and a password of at least 6 characters are required.' });
        return;
      }
      if (!isValidGoogleEmail(email)) {
        sendJson(response, 400, { error: 'Please use a valid Gmail address.' });
        return;
      }
      const database = readDatabase();
      if (database.users.some((user) => user.email === email)) {
        sendJson(response, 409, { error: 'An account with that email already exists.' });
        return;
      }
      const salt = crypto.randomBytes(16).toString('hex');
      const user = {
        id: crypto.randomUUID(), name, email, role: 'user', salt,
        passwordHash: crypto.scryptSync(password, salt, 64).toString('hex')
      };
      database.users.push(user);
      writeDatabase(database);
      const token = createAccessToken(user.id, 'user');
      sendJson(response, 201, { message: 'Account created.', token, user: accountUser(user) });
    });
    return;
  }

  if (request.url === '/api/auth/signin' && request.method === 'POST') {
    readRequestBody(request, async (error, body) => {
      if (error) { sendJson(response, 400, { error: error.message }); return; }
      if (!await verifyCaptcha(body.recaptchaToken, request.socket.remoteAddress)) { sendJson(response, 400, { error: 'Please complete the CAPTCHA and try again.', captchaInvalid: true }); return; }
      const email = String(body.email || '').trim().toLowerCase();
      const password = String(body.password || '');
      if (!isValidGoogleEmail(email)) {
        sendJson(response, 400, { error: 'Please use a valid Gmail address.' });
        return;
      }
      const database = readDatabase();
      const user = database.users.find((candidate) => candidate.email === email);
      if (!user) { sendJson(response, 401, { error: 'Email or password is incorrect.' }); return; }
      if (!user.salt || !user.passwordHash) { sendJson(response, 401, { error: 'Use Continue with Google for this account.' }); return; }
      const passwordHash = crypto.scryptSync(password, user.salt, 64).toString('hex');
      if (!crypto.timingSafeEqual(Buffer.from(passwordHash), Buffer.from(user.passwordHash))) {
        sendJson(response, 401, { error: 'Email or password is incorrect.' });
        return;
      }
      const token = createAccessToken(user.id, 'user');
      sendJson(response, 200, { token, user: accountUser(user) });
    });
    return;
  }

  if (request.url === '/api/auth/admin/signin' && request.method === 'POST') {
    readRequestBody(request, async (error, body) => {
      if (error) { sendJson(response, 400, { error: error.message }); return; }
      if (!await verifyCaptcha(body.recaptchaToken, request.socket.remoteAddress)) { sendJson(response, 400, { error: 'Please complete the CAPTCHA and try again.', captchaInvalid: true }); return; }
      const email = String(body.email || '').trim().toLowerCase();
      const password = String(body.password || '');
      const passwordMatches = password.length === adminPassword.length && crypto.timingSafeEqual(Buffer.from(password), Buffer.from(adminPassword));
      if (email !== adminEmail || !passwordMatches) {
        sendJson(response, 401, { error: 'Admin email or password is incorrect.' });
        return;
      }
      const token = createAccessToken('admin', 'admin');
      sendJson(response, 200, { token, user: publicUser({ id: 'admin', name: 'Administrator', email: adminEmail, role: 'admin' }) });
    });
    return;
  }

  if (request.url === '/api/auth/me' && request.method === 'GET') {
    const database = readDatabase();
    const user = getAuthenticatedUser(request, database);
    if (!user) { sendJson(response, 401, { error: 'Please sign in.' }); return; }
    sendJson(response, 200, accountUser(user));
    return;
  }

  if (request.url === '/api/auth/logout' && request.method === 'POST') {
    const authorization = request.headers.authorization || '';
    const token = authorization.startsWith('Bearer ') ? authorization.slice(7) : '';
    const claims = verifyAccessToken(token);
    if (!claims) { sendJson(response, 401, { error: 'A valid Bearer token is required.' }); return; }
    mysqlDatabase.revokeToken(claims.jti, new Date(claims.exp * 1000))
      .then(() => sendJson(response, 200, { message: 'Signed out.' }))
      .catch((error) => {
        console.error('Failed to revoke API token:', error.message);
        sendJson(response, 500, { error: 'Could not sign out. Please try again.' });
      });
    return;
  }

  if (request.url === '/api/account/profile' && request.method === 'PATCH') {
    const database = readDatabase();
    const user = requireRole(request, response, database, 'user');
    if (!user) return;
    readRequestBody(request, (error, body) => {
      if (error) { sendJson(response, 400, { error: error.message }); return; }
      const phone = String(body?.phone || '').trim();
      const location = String(body?.location || '').trim();
      if (phone.length > 40 || location.length > 200) { sendJson(response, 400, { error: 'Phone number must be 40 characters or fewer and location 200 characters or fewer.' }); return; }
      user.phone = phone;
      user.location = location;
      writeDatabase(database);
      sendJson(response, 200, accountUser(user));
    });
    return;
  }

  if (request.url === '/api/account/wallet' && request.method === 'GET') {
    const database = readDatabase();
    const user = requireRole(request, response, database, 'user');
    if (!user) return;
    sendJson(response, 200, { balance: Number(user.walletBalance) || 0 });
    return;
  }

  if (request.url === '/api/account/wallet' && request.method === 'POST') {
    const database = readDatabase();
    const user = requireRole(request, response, database, 'user');
    if (!user) return;
    readRequestBody(request, (error, body) => {
      if (error) { sendJson(response, 400, { error: error.message }); return; }
      const amount = Number(body?.amount);
      if (!Number.isFinite(amount) || amount <= 0 || amount > 100000) {
        sendJson(response, 400, { error: 'Enter a valid wallet amount between 0 and 100000.' });
        return;
      }
      user.walletBalance = (Number(user.walletBalance) || 0) + amount;
      writeDatabase(database);
      sendJson(response, 200, { balance: user.walletBalance });
    });
    return;
  }

  if (request.url === '/api/account' && request.method === 'DELETE') {
    const database = readDatabase();
    const user = requireRole(request, response, database, 'user');
    if (!user) return;
    database.users = database.users.filter((candidate) => candidate.id !== user.id);
    database.orders = database.orders.filter((order) => order.userId !== user.id);
    writeDatabase(database);
    sendJson(response, 200, { message: 'Account and associated orders deleted.' });
    return;
  }

  if (pathname === '/api/admin/dashboard' && request.method === 'GET') {
    const database = readDatabase();
    if (!requireRole(request, response, database, 'admin')) return;
    const deliveryAgents = database.users.filter((user) => user.role === 'delivery_agent').map((agent) => ({ ...publicUser(agent), online: agent.approvalStatus === 'approved' && agent.lastSeen && Date.now() - Date.parse(agent.lastSeen) < 5 * 60 * 1000 }));
    sendJson(response, 200, { restaurants: database.restaurants, menu: database.menu, orders: database.orders.map((order) => orderView(database, order)), deliveryAgents });
    return;
  }

  if (request.url === '/api/admin/restaurants' && request.method === 'POST') {
    const database = readDatabase();
    if (!requireRole(request, response, database, 'admin')) return;
    readRequestBody(request, (error, body) => {
      if (error || !String(body.name || '').trim()) { sendJson(response, 400, { error: 'Restaurant name is required.' }); return; }
      const restaurant = { id: crypto.randomUUID(), name: String(body.name).trim(), address: String(body.address || '').trim(), createdAt: new Date().toISOString() };
      database.restaurants.push(restaurant); writeDatabase(database); sendJson(response, 201, restaurant);
    });
    return;
  }

  if (pathname.startsWith('/api/admin/restaurants/') && request.method === 'DELETE') {
    const database = readDatabase();
    if (!requireRole(request, response, database, 'admin')) return;
    const restaurantId = pathname.split('/').pop();
    const originalLength = database.restaurants.length;
    database.restaurants = database.restaurants.filter((restaurant) => restaurant.id !== restaurantId);
    if (database.restaurants.length === originalLength) { sendJson(response, 404, { error: 'Restaurant not found.' }); return; }
    writeDatabase(database); sendJson(response, 200, { message: 'Restaurant deleted.' });
    return;
  }

  if (request.url === '/api/admin/menu' && request.method === 'POST') {
    const database = readDatabase();
    if (!requireRole(request, response, database, 'admin')) return;
    readRequestBody(request, (error, body) => {
      const price = Number(body?.price);
      if (error || !String(body?.name || '').trim() || !Number.isFinite(price) || price < 0) { sendJson(response, 400, { error: 'Name and a valid non-negative price are required.' }); return; }
      const item = { id: database.menu.reduce((max, menuItem) => Math.max(max, Number(menuItem.id) || 0), 0) + 1, name: String(body.name).trim(), description: String(body.description || '').trim(), price, category: String(body.category || 'Mains').trim() };
      database.menu.push(item); writeDatabase(database); sendJson(response, 201, item);
    });
    return;
  }

  if (pathname.startsWith('/api/admin/menu/') && request.method === 'DELETE') {
    const database = readDatabase();
    if (!requireRole(request, response, database, 'admin')) return;
    const itemId = Number(pathname.split('/').pop());
    const originalLength = database.menu.length;
    database.menu = database.menu.filter((item) => Number(item.id) !== itemId);
    if (database.menu.length === originalLength) { sendJson(response, 404, { error: 'Menu item not found.' }); return; }
    writeDatabase(database); sendJson(response, 200, { message: 'Menu item deleted.' });
    return;
  }

  if (pathname.startsWith('/api/admin/delivery-agents/') && request.method === 'PATCH') {
    const database = readDatabase();
    if (!requireRole(request, response, database, 'admin')) return;
    const agent = database.users.find((user) => user.id === pathname.split('/').pop() && user.role === 'delivery_agent');
    if (!agent) { sendJson(response, 404, { error: 'Delivery agent not found.' }); return; }
    readRequestBody(request, (error, body) => {
      if (error || !['approved', 'rejected'].includes(body.status)) { sendJson(response, 400, { error: 'Status must be approved or rejected.' }); return; }
      agent.approvalStatus = body.status; writeDatabase(database); sendJson(response, 200, publicUser(agent));
    });
    return;
  }

  if (pathname.startsWith('/api/admin/orders/') && request.method === 'PATCH') {
    const database = readDatabase();
    if (!requireRole(request, response, database, 'admin')) return;
    const order = database.orders.find((candidate) => candidate.id === pathname.split('/').pop());
    if (!order) { sendJson(response, 404, { error: 'Order not found.' }); return; }
    readRequestBody(request, (error, body) => {
      if (error || !['current', 'completed', 'cancelled', 'failed'].includes(body.status)) { sendJson(response, 400, { error: 'Invalid order status.' }); return; }
      order.status = body.status; writeDatabase(database); sendJson(response, 200, orderView(database, order));
    });
    return;
  }

  if (pathname === '/api/agent/dashboard' && request.method === 'GET') {
    const database = readDatabase();
    const agent = requireRole(request, response, database, 'delivery_agent');
    if (!agent) return;
    agent.lastSeen = new Date().toISOString(); writeDatabase(database);
    sendJson(response, 200, { availableOrders: database.orders.filter((order) => order.status === 'current' && !order.deliveryAgentId).map((order) => orderView(database, order)), myOrders: database.orders.filter((order) => order.deliveryAgentId === agent.id).map((order) => orderView(database, order)) });
    return;
  }

  if (pathname.startsWith('/api/agent/orders/') && pathname.endsWith('/accept') && request.method === 'PATCH') {
    const database = readDatabase();
    const agent = requireRole(request, response, database, 'delivery_agent');
    if (!agent) return;
    const orderId = pathname.split('/')[4];
    const order = database.orders.find((candidate) => candidate.id === orderId);
    if (!order) { sendJson(response, 404, { error: 'Order not found.' }); return; }
    if (order.status !== 'current' || order.deliveryAgentId) { sendJson(response, 409, { error: 'This order has already been accepted by another agent or is no longer available.' }); return; }
    order.deliveryAgentId = agent.id; order.deliveryAgentName = agent.name; order.acceptedAt = new Date().toISOString();
    writeDatabase(database); sendJson(response, 200, orderView(database, order));
    return;
  }

  if (request.url === '/api/menu' && request.method === 'GET') {
    const database = readDatabase();
    if (!getAuthenticatedUser(request, database)) { sendJson(response, 401, { error: 'Please sign in.' }); return; }
    sendJson(response, 200, database.menu);
    return;
  }

  if (request.url === '/api/restaurants' && request.method === 'GET') {
    const database = readDatabase();
    if (!getAuthenticatedUser(request, database)) { sendJson(response, 401, { error: 'Please sign in.' }); return; }
    sendJson(response, 200, database.restaurants);
    return;
  }

  if (request.url === '/api/orders' && request.method === 'POST') {
    const database = readDatabase();
    const user = getAuthenticatedUser(request, database);
    if (!user) { sendJson(response, 401, { error: 'Please sign in.' }); return; }
    readRequestBody(request, (error, order) => {
      try {
        if (error) throw error;
        if (!order.customerName || !Array.isArray(order.items) || order.items.length === 0) {
          sendJson(response, 400, { error: 'A customer name and at least one item are required.' });
          return;
        }
        if (order.restaurantId && !database.restaurants.some((restaurant) => restaurant.id === order.restaurantId)) {
          sendJson(response, 400, { error: 'That restaurant is no longer available. Refresh the page and try again.' });
          return;
        }

        const savedOrder = {
          id: crypto.randomUUID(),
          userId: user.id,
          customerName: order.customerName.trim(),
          items: order.items,
          total: Number(order.total) || 0,
          status: 'current',
          restaurantId: order.restaurantId || database.restaurants[0]?.id || null,
          createdAt: new Date().toISOString()
        };
        database.orders.push(savedOrder);
        writeDatabase(database);
        sendJson(response, 201, savedOrder);
      } catch (requestError) {
        sendJson(response, 400, { error: requestError.message || 'Request body must be valid JSON.' });
      }
    });
    return;
  }

  sendJson(response, 404, { error: 'API route not found.' });
}

async function startServer() {
  try {
    if (!jwtSecret || Buffer.byteLength(jwtSecret) < 32) {
      throw new Error('Set JWT_SECRET to a random secret of at least 32 bytes in backend/.env.');
    }
    await mysqlDatabase.initializeDatabase();
    if (!await mysqlDatabase.verifyDatabase()) {
      throw new Error('MySQL app_state table was not found.');
    }

    const server = http.createServer(handleRequest);
    server.listen(PORT, () => {
      console.log(`Backend API running at http://localhost:${PORT}`);
      console.log(`Connected to MySQL database: ${process.env.MYSQL_DATABASE || 'restuarent'}`);
    });

    if (fs.existsSync(certificatePath)) {
      const secureServer = https.createServer({
        pfx: fs.readFileSync(certificatePath),
        passphrase: certificatePassword
      }, handleRequest);
      secureServer.listen(HTTPS_PORT, () => {
        console.log(`Backend HTTPS API running at https://localhost:${HTTPS_PORT}`);
      });
    } else {
      console.warn('HTTPS certificate not found. The app is running on HTTP only.');
    }
  } catch (error) {
    console.error('Failed to start backend:', error.message);
    process.exitCode = 1;
  }
}

startServer();
