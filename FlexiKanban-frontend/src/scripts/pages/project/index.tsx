/**
 * @module ProjectIndex
 * @description Точка входа страницы и связывание presenter/view слоя.
 */

import { useProjectPagePresenter } from './hooks/useProjectPage';
import { ProjectPageView } from './views/project';

const ProjectPage = () => {
    const props = useProjectPagePresenter();
    return <ProjectPageView {...props} />;
};

export default ProjectPage;
