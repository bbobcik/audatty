# Sign-in fails

The server is reached, but it does not accept your sign-in.

## Message

A window with **Authentication Failure** or **Private-Key Failure** in its title says what was refused.

## Likely causes

| Method | Usual cause |
|---|---|
| Password | A wrong user name or password, or password sign-in disabled on the server |
| Private key | The public key is not installed for this account, or the wrong file is chosen |
| Keyboard-interactive | A wrong answer, or an expired one-time code |

## Checks

1. Check **Username** in the profile.
2. Check the method on the **Authentication** page, and whether it is inherited.
3. For a key, open **SSH Key Enrollment…** on the profile and select **Verify Login**.
4. Connect again and enter the credentials carefully.

## When to contact the administrator

- The same credentials work nowhere.
- The account is locked or the server no longer allows your method.

## Related topics

- {topic:trust.authentication}
- {topic:trust.key-enrollment}
