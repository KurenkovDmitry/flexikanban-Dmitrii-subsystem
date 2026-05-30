/**
 * @module EmailConfirmationIndex
 * @description Точка входа страницы и связывание presenter/view слоя.
 */

import { useEmailConfirmationPresenter } from './hooks/useEmailConfirmation';
import { EmailConfirmationView } from './views/EmailConfirmation.view';

/**
 * Контейнер страницы подтверждения email.
 * @returns {JSX.Element} Страница подтверждения email
 */
const EmailConfirmation = () => {
    const props = useEmailConfirmationPresenter();
    return <EmailConfirmationView {...props} />;
};

export default EmailConfirmation;
