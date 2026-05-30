/**
 * @module ResetPasswordIndex
 * @description Точка входа страницы и связывание presenter/view слоя.
 */

import { useResetPasswordPresenter } from './hooks/useResetPassword';
import { ResetPasswordView } from './views/ResetPassword.view';

/**
 * Контейнер страницы сброса пароля.
 * @returns {JSX.Element} Страница сброса пароля
 */
const ResetPassword = () => {
    const props = useResetPasswordPresenter();
    return <ResetPasswordView {...props} />;
};

export default ResetPassword;
