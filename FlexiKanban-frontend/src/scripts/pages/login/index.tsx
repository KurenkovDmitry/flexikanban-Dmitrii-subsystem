/**
 * @module LoginIndex
 * @description Точка входа страницы и связывание presenter/view слоя.
 */

import { useLoginPresenter } from './hooks/useLogin';
import { LoginView } from './views/login';

/**
 * Контейнер страницы входа.
 * @returns {JSX.Element} Страница входа
 */
const Login = () => {
    const props = useLoginPresenter();
    return <LoginView {...props} />;
};

export default Login;
