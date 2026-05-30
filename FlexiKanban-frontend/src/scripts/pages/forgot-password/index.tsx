/**
 * @module ForgotPasswordIndex
 * @description Точка входа страницы и связывание presenter/view слоя.
 */

import { useForgotPasswordPresenter } from './hooks/useForgotPassword';
import { ForgotPasswordView } from './views/ForgotPassword.view';

/**
 * Контейнер страницы восстановления пароля.
 * @returns {JSX.Element} Страница восстановления пароля
 */
const ForgotPassword = () => {
    const props = useForgotPasswordPresenter();
    return <ForgotPasswordView {...props} />;
};

export default ForgotPassword;
