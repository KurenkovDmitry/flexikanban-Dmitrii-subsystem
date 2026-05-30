/**
 * @module RegistrationIndex
 * @description Точка входа страницы и связывание presenter/view слоя.
 */

import { useRegisterPresenter } from './hooks/useRegister';
import { RegisterView } from './views/register';

/**
 * Контейнер страницы регистрации.
 * @returns {JSX.Element} Страница регистрации
 */
const Register = () => {
    const props = useRegisterPresenter();
    return <RegisterView {...props} />;
};

export default Register;
