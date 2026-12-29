package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import java.util.List;

/**
 * Sends the e-mails about accounts: a credential changed (security audit SEC-030), an account was approved, someone
 * became an administrator, a registration waits. See docs/account-notices.md.
 * <p>
 * <strong>After the commit</strong>, not inside the transaction: a change that rolls back must not be announced, and
 * a mail server that is down must not undo a change that succeeded. Without a transaction (none is expected, every
 * caller is transactional) the event is dropped rather than sent early, which is the default of
 * {@link TransactionalEventListener}.
 */
@Log4j2
@Component
public class AccountChangeNotifier {

    private final MailService mailService;
    private final UsersRepository usersRepository;

    public AccountChangeNotifier(MailService mailService, UsersRepository usersRepository) {
        this.mailService = mailService;
        this.usersRepository = usersRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void notifyHolder(AccountChangedEvent event) {
        log.info("Sending an account change notice to user {} ({})", event.userId(), event.changes());
        mailService.sendAccountChangeNotice(event.notifiedEmail(), event.changes());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void welcomeAdministrator(AdminNamedEvent event) {
        log.info("Telling user {} that they are an administrator", event.userId());
        mailService.sendAdminNamedNotice(event.email());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void welcomeMember(AccountApprovedEvent event) {
        log.info("Telling user {} that their account is approved", event.userId());
        mailService.sendAccountApprovedNotice(event.email());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void tellAdministrators(RegistrationWaitingEvent event) {
        List<String> addresses = usersRepository.findActiveHoldersEmails(AccountRoles.ADMIN);
        log.info("Telling {} administrators that account {} waits for approval", addresses.size(), event.userId());
        addresses.forEach(mailService::sendRegistrationNotice);
    }
}
