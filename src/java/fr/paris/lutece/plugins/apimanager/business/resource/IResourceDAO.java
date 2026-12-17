/*
 * Copyright (c) 2002-2025, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */

package fr.paris.lutece.plugins.apimanager.business.resource;

import fr.paris.lutece.plugins.apimanager.business.IDAO;
import fr.paris.lutece.plugins.apimanager.business.api.Api;
import fr.paris.lutece.portal.service.plugin.Plugin;
import fr.paris.lutece.util.ReferenceList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * IResourceDAO Interface
 */
public interface IResourceDAO extends IDAO<Resource>
{
    List<String> getEnvForApiUuid(String apiUuid, Plugin plugin);

    List<String> getDistinctApiUuidsByEnv(String envUuid, Plugin plugin);

    /**
     * Link the specified Resource to the specified instance UUID.
     *
     * @param resource
     *            the Resource
     * @param instanceUuid
     *            the instance UUID
     */
    void linkInstance(Resource resource, String instanceUuid, Plugin plugin );

    /**
     * Updates the priority of the route of a resource, and nothing else
     *
     * @param strUuid
     *            the resource uuid
     * @param nPriority
     *            the priority, or null to compute it from the matcher
     * @param plugin
     *            the plugin
     */
    void storePriority( String strUuid, Integer nPriority, Plugin plugin );
    void removeInstanceLinks(Resource resource, Plugin plugin );
}
