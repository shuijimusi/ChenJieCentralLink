const API_KEY = 'anyv-api-key';

export function getApiKey() {
  return localStorage.getItem(API_KEY) || '';
}

export function setApiKey(value) {
  localStorage.setItem(API_KEY, value);
}

export function removeApiKey() {
  localStorage.removeItem(API_KEY);
}
