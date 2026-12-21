'use strict';

const form = document.querySelector('#setup');
const tokenField = document.querySelector('#token');
const sendButton = document.querySelector('#send');
const message = document.querySelector('#status');

form.addEventListener('submit', async (event) => {
  event.preventDefault();
  const token = tokenField.value.trim();
  if (!/^mgst_[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]$/.test(token)) {
    message.textContent = 'Paste the full SDK token from your Muse Gadget settings.';
    return;
  }
  sendButton.disabled = true;
  message.textContent = 'Sending to Portal…';
  try {
    if (!globalThis.crypto || !globalThis.crypto.getRandomValues) throw new Error("Secure randomness unavailable");
    const response = await fetch('/key', { cache: 'no-store' });
    if (!response.ok) throw new Error('Receiver unavailable');
    const key = forge.pki.publicKeyFromPem(await response.text());
    const encrypted = key.encrypt(token, 'RSA-OAEP', {
      md: forge.md.sha256.create(),
      mgf1: { md: forge.md.sha256.create() }
    });
    const result = await fetch('/token', {
      method: 'POST',
      headers: { 'Content-Type': 'text/plain' },
      body: forge.util.encode64(encrypted)
    });
    if (!result.ok) throw new Error('Transfer rejected');
    const { code } = await result.json();
    tokenField.value = '';
    tokenField.disabled = true;
    message.textContent = 'Check that the Portal shows ' + code + ', then confirm on the Portal.';
  } catch (failure) {
    sendButton.disabled = false;
    message.textContent = 'Transfer failed. Reopen Paste over Wi-Fi on the Portal and reload this page.';
  }
});

window.addEventListener('pagehide', () => { tokenField.value = ''; });
