# Account change notices

When a credential of an account changes, its holder gets a short e-mail saying what changed and what to do if it was
not them (security audit SEC-030). Before, a password change, an e-mail change or a completed reset sent nothing, so a
takeover went unnoticed by the person it was done to.

## What is announced, to whom

| Change | Through | Notice sent to |
|---|---|---|
| Password | `PUT /users/update` | the account's address |
| E-mail | `PUT /users/update` | the **old** address |
| Username (the login name, see [credential-changes.md](credential-changes.md)) | `PUT /users/update` | the account's address |
| Password reset completed | `PUT /users/reinit-password` | the account's address |
| Second factor turned on, or moved to another phone | `POST /users/two-factor/setup/completion` | the account's address |
| Second factor turned off | `POST /users/two-factor/disable` | the account's address |
| Second factor reset by an administrator | `POST /admin/members/{id}/two-factor-reset` | the account's address |

Someone made an administrator gets a welcome instead of a notice (`sendAdminNamedNotice`): nothing of theirs changed
that they should worry about ([admin-role.md](admin-role.md)). So does a new member once approved
(`sendAccountApprovedNotice`), and the administrators are told that a registration waits (`sendRegistrationNotice`,
[account-approval.md](account-approval.md)). They all leave after the commit as well.

Several changes in one request make **one** e-mail that lists them, sent to the address the account had before the
request. The old address for an e-mail change is the whole point: whoever took the account changed the address so that
the owner would not hear of it. Nothing is sent to the new address, whose holder made the change. A first or last name
change, a refused change and an e-mail "changed" to the one already there announce nothing.

## What it says

French, in the « tu » of the whole interface, plain text, no link:

- the list of what changed;
- « Si c'est toi, tu n'as rien à faire. »;
- if it was not them: choose a new password with « Mot de passe oublié », then write to the site's contact. After an
  **e-mail change** that advice is useless (the reset link now goes to the new address), so the notice only says to
  write to the contact at once.

No link on purpose: a security e-mail with a link is what a phishing e-mail looks like, and the member knows where the
site is. The contact is `app.mail.contact` (`MAIL_CONTACT`, by default the contact of the legal notice). The password
reset e-mail is in French as well now, and says how long its link lasts (`app.password-reset.token-expiry-minutes`).

## Sent after the commit

`UserService` publishes an `AccountChangedEvent` inside the transaction of the change; `AccountChangeNotifier` sends the
e-mail on `@TransactionalEventListener(AFTER_COMMIT)`:

- a change that rolls back (a 409 on the new username, a database failure) is never announced;
- a mail server that is down does not undo a change that succeeded: the failure is logged, as for the reset e-mail.

It is still sent on the request's thread, after the commit and before the response: a slow SMTP server makes the
account form slower to answer, not wrong. At this site's scale that is simpler than an asynchronous queue, which would
also need somewhere to keep the e-mails a restart would otherwise lose.

**No test sends a real e-mail**: the tests' `application.properties` points the mail server at a port nothing listens
on. A registration writes to every administrator of the database, and the development one has real ones. What goes out
over HTTP is checked with a mocked `MailService`, in the one context `TwoFactorHttpSupport` gives its subclasses: each
context costs the suite a connection pool, which the CI database ran out of.
`UserServiceTest` covers what is published, `AccountChangeNotifierTest` that it is sent after the commit, and
`SmtpMailServiceTest` what the e-mail says.
