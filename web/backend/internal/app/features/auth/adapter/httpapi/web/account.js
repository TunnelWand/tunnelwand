'use strict';

(function () {
  var form = document.getElementById('form');
  var status = document.getElementById('status');

  var action = form.dataset.action;

  // The token is in the fragment, which is never sent to a server. Take it and
  // clear it from the address bar and history.
  var token = new URLSearchParams(window.location.hash.slice(1)).get('token');
  window.history.replaceState(null, '', window.location.pathname);

  function show(message, ok) {
    status.textContent = message;
    status.className = ok ? 'ok' : 'error';
  }

  // Asking for a reset link is the one action that needs no token.
  if (!token && action !== 'forgot') {
    form.hidden = true;
    show('This link is incomplete. Open the link from your email again.', false);
    return;
  }

  form.addEventListener('submit', function (event) {
    event.preventDefault();
    var body = { token: token };
    var path = 'api/v1/auth/verify-email';

    if (action === 'forgot') {
      var email = document.getElementById('email').value.trim();
      if (!email) {
        show('Enter your email address.', false);
        return;
      }
      body = { email: email };
      path = 'api/v1/auth/forgot-password';
    } else {
      var password = document.getElementById('password').value;
      if (action === 'reset') {
        if (password.length < 8) {
          show('Password must be at least 8 characters.', false);
          return;
        }
        if (password !== document.getElementById('confirm').value) {
          show('The passwords do not match.', false);
          return;
        }
        path = 'api/v1/auth/reset-password';
      } else if (!password) {
        show('Enter your password.', false);
        return;
      }
      body.password = password;
    }

    var button = form.querySelector('button');
    button.disabled = true;
    show('Please wait...', true);

    fetch(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      credentials: 'omit'
    })
      .then(function (res) {
        return res.json().then(function (json) {
          show(json.message || 'Request failed.', res.ok);
          if (res.ok) {
            form.hidden = true;
            form.reset();
          } else {
            button.disabled = false;
          }
        });
      })
      .catch(function () {
        show('Could not reach the server. Try again.', false);
        button.disabled = false;
      });
  });
})();
